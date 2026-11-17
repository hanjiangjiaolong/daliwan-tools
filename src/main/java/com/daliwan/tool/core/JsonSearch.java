package com.daliwan.tool.core;

import java.util.ArrayList;
import java.util.List;

/**
 * JSON 工具页的查找逻辑：文本与树两种形态共用同一套匹配规则。
 *
 * <p>匹配规则刻意保持最朴素——大小写可选的子串匹配，不支持正则与通配符。
 * 「这段 JSON 里到底有没有这个词」是查找的第一诉求，正则只会让输入框
 * 变成第二个需要调试的地方。
 *
 * <p>树视图匹配的是<b>语义内容</b>而非原文：键名直接比对，叶子值取
 * {@link JsonTreeNode#value()}（字符串已去引号、已还原转义），因此搜
 * {@code 张三} 能命中 {@code "name": "张三"}。容器节点没有「值」，只匹配键名。
 */
public final class JsonSearch {

    private JsonSearch() {
    }

    /**
     * 在文本里找出所有不重叠的出现位置。
     *
     * @param text          被搜的全文
     * @param query         查找词；空串或 null 时返回空列表
     * @param caseSensitive 是否区分大小写
     * @return 每个元素是 {@code [start, end)} 区间，按出现顺序排列
     */
    public static List<int[]> findAll(String text, String query, boolean caseSensitive) {
        List<int[]> ranges = new ArrayList<>();
        if (text == null || query == null || query.isEmpty() || query.length() > text.length()) {
            return ranges;
        }
        String haystack = caseSensitive ? text : text.toLowerCase(java.util.Locale.ROOT);
        String needle = caseSensitive ? query : query.toLowerCase(java.util.Locale.ROOT);
        int from = 0;
        int index = haystack.indexOf(needle, from);
        while (index >= 0) {
            ranges.add(new int[]{index, index + needle.length()});
            from = index + needle.length();
            index = haystack.indexOf(needle, from);
        }
        return ranges;
    }

    /**
     * 在树里找出所有命中的节点（先序遍历，与树视图的展示顺序一致）。
     *
     * <p>命中条件：键名包含查找词，或（叶子节点）值包含查找词。
     * 同一节点键和值都命中只记一次。父节点命中不代表子节点被排除——
     * 数组的第 0 个元素命中后，它的子节点里可能还有更精确的匹配，都该能跳到。
     *
     * @param root          树的根节点
     * @param query         查找词；空串或 null 时返回空列表
     * @param caseSensitive 是否区分大小写
     */
    public static List<JsonTreeNode> findNodes(JsonTreeNode root, String query,
                                                boolean caseSensitive) {
        List<JsonTreeNode> matches = new ArrayList<>();
        if (root == null || query == null || query.isEmpty()) {
            return matches;
        }
        collect(root, query, caseSensitive, matches);
        return matches;
    }

    private static void collect(JsonTreeNode node, String query, boolean caseSensitive,
                                List<JsonTreeNode> matches) {
        if (contains(node.key(), query, caseSensitive)
                || (!node.type().isContainer() && contains(node.value(), query, caseSensitive))) {
            matches.add(node);
        }
        for (JsonTreeNode child : node.children()) {
            collect(child, query, caseSensitive, matches);
        }
    }

    private static boolean contains(String text, String query, boolean caseSensitive) {
        if (text == null) {
            return false;
        }
        if (caseSensitive) {
            return text.contains(query);
        }
        return text.toLowerCase(java.util.Locale.ROOT)
                .contains(query.toLowerCase(java.util.Locale.ROOT));
    }
}
