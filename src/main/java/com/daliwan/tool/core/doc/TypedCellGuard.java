package com.daliwan.tool.core.doc;

import stirling.software.officeconvert.sheet.CellValue;
import stirling.software.officeconvert.sheet.NumberFormat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 给「自动识别数值」上一层保险。
 *
 * <p>PDF 转 Excel 时把数字认成真正的数值是好事：金额、数量能直接参与计算。
 * 但 PDF 里的数字不都是数：版本号 {@code 1.10} 被当数值就成了 {@code 1.1}，
 * 编码 {@code 007} 成了 {@code 7}，长流水号会被 Excel 转成科学计数。这类
 * 信息一旦改写就没法还原，所以宁可让它留在文本里。
 *
 * <p>难点在于 {@code 1.10} 和 {@code 16.00} 长得一模一样：前者是版本号，
 * 后者是金额。这里用<b>列内小数位的一致性</b>来区分 —— 金额列的小数位是
 * 固定的（整列都是两位），版本号列则长短不一（{@code 1.0} / {@code 1.1} /
 * {@code 1.10}）。所以只有当某个数的位数与它所在列的多数位数不一致、
 * 并且末位是 {@code 0}（数值化一定丢字）时才降级为文本。
 *
 * <p>除了尾零，还有四类直接判为文本，它们要么一定丢信息，要么超出 Excel
 * 的精度或样式能力：
 * <ol>
 *   <li>带前导零（{@code 007}）或多段点分（{@code 1.10.3}）；</li>
 *   <li>位数 ≥ 12 的长数字（流水号、条码）；</li>
 *   <li>混有字母（{@code V1.10}、{@code 1.5GB}）—— 字母会被解析器吃掉；</li>
 *   <li>有效数字超过 15 位（Excel 只能精确到 15 位）。</li>
 * </ol>
 */
public final class TypedCellGuard {

    /** 与上游 {@code CellTyper} 同口径：前导零、多段点分、长数字都是编码。 */
    private static final Pattern CODE_SHAPED =
            Pattern.compile("0[0-9]+|[0-9]+(\\.[0-9]+){2,}|[0-9]{12,}");

    private static final Pattern LETTER = Pattern.compile("[A-Za-z]");

    /** Excel 能精确表示的最大有效位数。 */
    private static final int MAX_DIGITS = 15;

    private TypedCellGuard() {
    }

    /**
     * 修正一列的单元格类型。
     *
     * @param raw    每个单元格的原始文本（与 {@code values} 一一对应）
     * @param values 上游识别出的单元格值
     * @return 修正后的单元格值，顺序与入参一致
     */
    public static List<CellValue> refine(List<String> raw, List<CellValue> values) {
        int size = Math.min(raw.size(), values.size());
        List<CellValue> out = new ArrayList<>(values);
        if (size == 0) {
            return out;
        }
        int mode = modeDecimals(raw, values);
        for (int i = 0; i < size; i++) {
            CellValue value = values.get(i);
            if (value == null || value.kind() != CellValue.Kind.NUMBER) {
                continue;
            }
            NumberFormat format = value.format();
            if (format != null && format.kind() == NumberFormat.Kind.PERCENT) {
                continue;
            }
            String text = value.text();
            if (text == null || text.isEmpty()) {
                continue;
            }
            String plain = text.strip();
            if (needsText(plain, mode)) {
                out.set(i, CellValue.text(text));
            }
        }
        return out;
    }

    /**
     * 单个值是否需要退回文本。
     *
     * @param text 原始文本（已 strip）
     * @param mode 该列多数值的小数位数，负数表示没有参照
     */
    static boolean needsText(String text, int mode) {
        if (text.isEmpty()) {
            return false;
        }
        if (CODE_SHAPED.matcher(NumberText.plain(text)).matches()) {
            return true;
        }
        if (LETTER.matcher(text).find()) {
            return true;
        }
        String digits = NumberText.digits(text);
        if (digits.length() > MAX_DIGITS) {
            return true;
        }
        int decimals = NumberText.decimals(text);
        // 只有「末位是 0 的小数」才会因为数值化丢字；位数与众数不同才说明它是编号。
        return decimals > 0 && text.endsWith("0") && mode >= 0 && decimals != mode;
    }

    /**
     * 该列多数值的小数位数。
     *
     * <p>只统计小数位大于 0 的值：整数在金额列和编号列里都常见，参考价值低。
     * 一个参照都没有时返回 -1，此时不做尾零判断。
     */
    private static int modeDecimals(List<String> raw, List<CellValue> values) {
        Map<Integer, Integer> counts = new HashMap<>();
        int size = Math.min(raw.size(), values.size());
        for (int i = 0; i < size; i++) {
            CellValue value = values.get(i);
            if (value == null || value.kind() != CellValue.Kind.NUMBER) {
                continue;
            }
            NumberFormat format = value.format();
            if (format != null && (format.kind() == NumberFormat.Kind.PERCENT
                    || format.kind() == NumberFormat.Kind.DATE)) {
                continue;
            }
            int decimals = NumberText.decimals(value.text());
            if (decimals > 0) {
                counts.merge(decimals, 1, Integer::sum);
            }
        }
        int best = -1;
        int most = 0;
        for (Map.Entry<Integer, Integer> entry : counts.entrySet()) {
            if (entry.getValue() > most) {
                most = entry.getValue();
                best = entry.getKey();
            }
        }
        return best;
    }

    /** 文本形态的取数助手，抽出来便于单测。 */
    static final class NumberText {

        private NumberText() {
        }

        /** 小数位数：最后一个点或逗号之后的字符数。 */
        static int decimals(String text) {
            if (text == null) {
                return 0;
            }
            int at = Math.max(text.lastIndexOf('.'), text.lastIndexOf(','));
            return at < 0 ? 0 : text.length() - at - 1;
        }

        /** 只留数字，用于长度判断。 */
        static String digits(String text) {
            StringBuilder sb = new StringBuilder(text.length());
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c >= '0' && c <= '9') {
                    sb.append(c);
                }
            }
            return sb.toString();
        }

        /** 去掉千分位分隔符，保留点号，用于编码形态匹配。 */
        static String plain(String text) {
            return text.replace(",", "");
        }
    }
}
