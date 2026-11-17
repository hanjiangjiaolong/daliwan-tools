package com.daliwan.tool.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonSearchTest {

    private static final String TEXT = """
            {"code":0,"name":"张三","tags":["Admin","admin"],"remark":"张三的备注"}""";

    private static final String TREE = """
            {"code":0,"data":{"list":[\
            {"id":1001,"name":"张三","remark":null},\
            {"id":1002,"name":"李四","remark":"试用期"}]}}""";

    @Test
    @DisplayName("文本查找返回每一处出现位置")
    void findsEveryOccurrence() {
        List<int[]> ranges = JsonSearch.findAll("aaa", "a", true);
        assertEquals(3, ranges.size());
        assertEquals(0, ranges.get(0)[0]);
        assertEquals(1, ranges.get(0)[1]);
        assertEquals(2, ranges.get(2)[0]);
    }

    @Test
    @DisplayName("不区分大小写时 Admin 与 admin 都命中")
    void ignoresCaseByDefault() {
        assertEquals(2, JsonSearch.findAll(TEXT, "admin", false).size());
        assertEquals(1, JsonSearch.findAll(TEXT, "admin", true).size());
    }

    @Test
    @DisplayName("匹配不重叠：aa 在 aaaa 里是两处而不是三处")
    void doesNotOverlap() {
        assertEquals(2, JsonSearch.findAll("aaaa", "aa", true).size());
    }

    @Test
    @DisplayName("空查找词或超长查找词返回空结果")
    void handlesEmptyQueries() {
        assertTrue(JsonSearch.findAll(TEXT, "", true).isEmpty());
        assertTrue(JsonSearch.findAll(TEXT, null, true).isEmpty());
        assertTrue(JsonSearch.findAll("a", "abc", true).isEmpty());
    }

    @Test
    @DisplayName("中文子串在原文里能定位到，位置可用来选中")
    void locatesChineseSubstring() {
        List<int[]> ranges = JsonSearch.findAll(TEXT, "张三", true);
        assertEquals(2, ranges.size());
        String first = TEXT.substring(ranges.get(0)[0], ranges.get(0)[1]);
        assertEquals("张三", first);
    }

    @Test
    @DisplayName("树查找同时命中键名与值")
    void findsNodesByKeyAndValue() throws Exception {
        JsonTreeNode root = JsonTreeBuilder.build(TREE);
        List<JsonTreeNode> byValue = JsonSearch.findNodes(root, "张三", true);
        assertEquals(1, byValue.size());
        assertEquals("$.data.list[0].name", byValue.get(0).path());

        List<JsonTreeNode> byKey = JsonSearch.findNodes(root, "remark", true);
        assertEquals(2, byKey.size());
        assertEquals("$.data.list[0].remark", byKey.get(0).path());
    }

    @Test
    @DisplayName("树查找的值已去引号，搜 name 不会因为引号而漏")
    void matchesUnquotedValues() throws Exception {
        JsonTreeNode root = JsonTreeBuilder.build(TREE);
        List<JsonTreeNode> matches = JsonSearch.findNodes(root, "试用期", true);
        assertEquals(1, matches.size());
        assertEquals("试用期", matches.get(0).value());
    }

    @Test
    @DisplayName("容器节点只按键名命中，不把「2 个字段」当成值")
    void containersMatchByKeyOnly() throws Exception {
        JsonTreeNode root = JsonTreeBuilder.build(TREE);
        assertTrue(JsonSearch.findNodes(root, "个字段", false).isEmpty());
        assertTrue(JsonSearch.findNodes(root, "list", false).size() == 1);
    }

    @Test
    @DisplayName("树查找结果按先序排列，与树视图顺序一致")
    void keepsPreOrder() throws Exception {
        JsonTreeNode root = JsonTreeBuilder.build(TREE);
        List<JsonTreeNode> matches = JsonSearch.findNodes(root, "id", true);
        assertEquals(List.of("$.data.list[0].id", "$.data.list[1].id"),
                matches.stream().map(JsonTreeNode::path).toList());
    }

    @Test
    @DisplayName("空查找词与空树都不抛异常")
    void handlesEmptyInputs() throws Exception {
        assertTrue(JsonSearch.findNodes(null, "x", true).isEmpty());
        assertTrue(JsonSearch.findNodes(JsonTreeBuilder.build(TREE), "", true).isEmpty());
    }
}
