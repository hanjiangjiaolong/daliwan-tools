package com.daliwan.tool.core.doc;

import org.junit.jupiter.api.Test;
import stirling.software.officeconvert.sheet.CellValue;
import stirling.software.officeconvert.sheet.NumberFormat;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link TypedCellGuard} 的类型降级规则。 */
class TypedCellGuardTest {

    private static CellValue number(String text, int decimals) {
        return number(text, Double.parseDouble(text.replace(",", "")), decimals);
    }

    private static CellValue number(String text, double value, int decimals) {
        return CellValue.number(text, value, NumberFormat.number(decimals, false, "", "", false, false));
    }

    @Test
    void keepsAmountColumnNumeric() {
        List<String> raw = List.of("16.00", "899.00", "100");
        List<CellValue> values = List.of(number("16.00", 2), number("899.00", 2), number("100", 0));

        List<CellValue> out = TypedCellGuard.refine(raw, values);

        assertTrue(out.get(0).kind() == CellValue.Kind.NUMBER);
        assertTrue(out.get(1).kind() == CellValue.Kind.NUMBER);
        assertTrue(out.get(2).kind() == CellValue.Kind.NUMBER);
    }

    @Test
    void turnsVersionNumberBackToText() {
        // 1.10 被解析成 1.1，末位就丢了；同一列里 1.0 / 1.9 都是一位小数。
        List<String> raw = List.of("1.0", "1.10", "1.9");
        List<CellValue> values = List.of(number("1.0", 1), number("1.10", 2), number("1.9", 1));

        List<CellValue> out = TypedCellGuard.refine(raw, values);

        assertEquals(CellValue.Kind.NUMBER, out.get(0).kind());
        assertEquals(CellValue.Kind.TEXT, out.get(1).kind());
        assertEquals("1.10", out.get(1).text());
        assertEquals(CellValue.Kind.NUMBER, out.get(2).kind());
    }

    @Test
    void keepsTrailingZeroWhenWholeColumnMatches() {
        // 整列都是两位小数，说明是金额，末位零要留着显示。
        List<String> raw = List.of("12.30", "5.80");
        List<CellValue> values = List.of(number("12.30", 2), number("5.80", 2));

        List<CellValue> out = TypedCellGuard.refine(raw, values);

        assertEquals(CellValue.Kind.NUMBER, out.get(0).kind());
        assertEquals(CellValue.Kind.NUMBER, out.get(1).kind());
    }

    @Test
    void rejectsLeadingZeroCode() {
        List<String> raw = List.of("007");
        List<CellValue> values = List.of(number("007", 0));

        List<CellValue> out = TypedCellGuard.refine(raw, values);

        assertEquals(CellValue.Kind.TEXT, out.get(0).kind());
        assertEquals("007", out.get(0).text());
    }

    @Test
    void rejectsLongNumber() {
        List<String> raw = List.of("100203177095");
        List<CellValue> values = List.of(number("100203177095", 0));

        List<CellValue> out = TypedCellGuard.refine(raw, values);

        assertEquals(CellValue.Kind.TEXT, out.get(0).kind());
    }

    @Test
    void rejectsLetterPrefix() {
        List<String> raw = List.of("V1.10");
        List<CellValue> values = List.of(number("V1.10", 1.1, 2));

        List<CellValue> out = TypedCellGuard.refine(raw, values);

        assertEquals(CellValue.Kind.TEXT, out.get(0).kind());
        assertEquals("V1.10", out.get(0).text());
    }

    @Test
    void rejectsMoreDigitsThanExcelCanHold() {
        List<String> raw = List.of("1.2345678901234567890");
        List<CellValue> values = List.of(number("1.2345678901234567890", 19));

        List<CellValue> out = TypedCellGuard.refine(raw, values);

        assertEquals(CellValue.Kind.TEXT, out.get(0).kind());
    }

    @Test
    void leavesTextCellsAlone() {
        List<String> raw = List.of("世达", "100203177095");
        List<CellValue> values = List.of(CellValue.text("世达"), CellValue.text("100203177095"));

        List<CellValue> out = TypedCellGuard.refine(raw, values);

        assertEquals(CellValue.Kind.TEXT, out.get(0).kind());
        assertEquals(CellValue.Kind.TEXT, out.get(1).kind());
    }

    @Test
    void ignoresPercentFormat() {
        List<String> raw = List.of("12.50%");
        List<CellValue> values = List.of(CellValue.number("12.50%", 0.125,
                NumberFormat.percent(2, false, false, false)));

        List<CellValue> out = TypedCellGuard.refine(raw, values);

        assertEquals(CellValue.Kind.NUMBER, out.get(0).kind());
    }

    @Test
    void decimalsCountsFromLastSeparator() {
        assertEquals(0, TypedCellGuard.NumberText.decimals("100"));
        assertEquals(2, TypedCellGuard.NumberText.decimals("1.10"));
        assertEquals(2, TypedCellGuard.NumberText.decimals("1.234,50"));
    }
}
