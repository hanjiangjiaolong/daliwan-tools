package com.daliwan.tool.core.license;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LicenseCodeTest {

    private static final String MACHINE = "0123456789ABCDEF0123456789ABCDEF";

    @Test
    @DisplayName("双重 MD5：机器码 → 注册码，结果固定")
    void computesDoubleMd5() {
        // 向量由 Python hashlib 独立算出：md5(md5(fp))，第一遍小写、第二遍大写
        assertEquals("F52F9E2B1670724A7E7E00FF6B9D7006",
                LicenseCode.forMachine(MACHINE));
        assertEquals("F52F9E2B1670724A7E7E00FF6B9D7006",
                LicenseCode.format(LicenseCode.forMachine(MACHINE)));
    }

    @Test
    @DisplayName("输错大小写、带连字符或空格都能规整")
    void normalizesInput() {
        String expected = "F52F9E2B1670724A7E7E00FF6B9D7006";
        assertTrue(LicenseCode.isValidFor(
                " f52f9e2b-1670724a-7e7e00ff-6b9d7006 ", MACHINE));
        assertTrue(LicenseCode.isValidFor("F52F9E2B 1670724A 7E7E00FF 6B9D7006", MACHINE));
        assertEquals(expected, LicenseCode.normalizeCode(
                "f52f9e2b-1670724a-7e7e00ff-6b9d7006"));
    }

    @Test
    @DisplayName("长度不对、含非十六进制字符直接判无效")
    void rejectsMalformed() {
        assertNull(LicenseCode.normalizeCode("1234"));
        assertNull(LicenseCode.normalizeCode("F52F9E2B-1670724A-7E7E00FF-6B9D700Z"));
        assertNull(LicenseCode.forMachine("not-a-machine-code"));
        assertFalse(LicenseCode.isValidFor(null, MACHINE));
        assertFalse(LicenseCode.isValidFor("", MACHINE));
    }

    @Test
    @DisplayName("别的机器的注册码不认")
    void rejectsOtherMachine() {
        String other = "FEDCBA9876543210FEDCBA9876543210";
        String code = LicenseCode.forMachine(other);
        assertFalse(LicenseCode.isValidFor(code, MACHINE));
    }

    @Test
    @DisplayName("统一输出 32 位大写，不再分组")
    void formatsAsPlainHex() {
        assertEquals("0123456789ABCDEF0123456789ABCDEF", LicenseCode.format(MACHINE));
        assertEquals("", LicenseCode.format(null));
        // 非法输入原样返回，方便界面显示用户刚敲的内容
        assertEquals("abc", LicenseCode.format("abc"));
    }
}
