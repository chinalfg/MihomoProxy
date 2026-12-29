package com.mihomobox.app;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.UnderlineSpan;

import java.util.ArrayList;
import java.util.List;

/**
 * 把后端渲染好的悬浮窗模板文本解析成带样式的 Spannable。
 *
 * 支持的语法（与 2TS-Flow-Monitor 自定义模板一致）：
 *   [文字](#HEX)     前景色，HEX 可为 3/4/6/8 位（RGB/ARGB/RRGGBB/AARRGGBB）
 *   [[值]](#HEX)     值本身带方括号时同样成立，显示为 [值] 并上色
 *   {标签}(#HEX)     底色块（自动配对比前景色，底色近透明时不强制）
 *   **粗**  *斜*  `等宽`  __下划线__  ~~删除线~~
 *   \t 制表符分栏：按各列最宽单元格补空格对齐（等宽空格方案，不用 TabStopSpan）
 *   反斜杠可转义语法字符本身，如 \[ 显示为 [
 *
 * 样式可嵌套，如 **[文字](#FF0000)** 或 [~~文字~~](#00FF00)。
 * 解析永不抛异常：任何失败都回退为纯文本（制表符换成两个空格）。
 */
public final class OverlayTextStyle {
    private OverlayTextStyle() {
    }

    /** 解析 #RGB / #ARGB / #RRGGBB / #AARRGGBB，失败返回 fallback。 */
    public static int parseColor(String s, int fallback) {
        if (s == null) return fallback;
        String t = s.trim();
        if (t.length() < 2 || t.charAt(0) != '#') return fallback;
        String hex = t.substring(1);
        int n = hex.length();
        if (n != 3 && n != 4 && n != 6 && n != 8) return fallback;
        for (int i = 0; i < n; i++) {
            if (Character.digit(hex.charAt(i), 16) < 0) return fallback;
        }
        return parseHexDigits(hex);
    }

    private static int parseHexDigits(String hex) {
        int n = hex.length();
        if (n == 3 || n == 4) {
            int[] v = new int[n];
            for (int i = 0; i < n; i++) {
                int d = Character.digit(hex.charAt(i), 16);
                v[i] = (d << 4) | d;
            }
            if (n == 3) {
                return Color.rgb(v[0], v[1], v[2]);
            }
            return Color.argb(v[0], v[1], v[2], v[3]);
        }
        long value = Long.parseLong(hex, 16);
        if (n == 6) {
            return (int) (0xFF000000L | value);
        }
        return (int) value;
    }

    /**
     * 解析模板文本。paint 用于制表符分栏时测量单元格宽度（须已设好字号），
     * 可为 null（退化为按字符显示宽度估算）。
     */
    public static CharSequence parse(String text, TextPaint paint) {
        if (text == null) return "";
        try {
            SpannableStringBuilder out = new SpannableStringBuilder();
            parseRange(text, 0, text.length(), out);
            expandTabs(out, paint);
            return out;
        } catch (Throwable t) {
            return text.replace("\t", "  ");
        }
    }

    private static boolean isSyntaxChar(char c) {
        return c == '[' || c == ']' || c == '{' || c == '}' || c == '(' || c == ')'
                || c == '*' || c == '_' || c == '~' || c == '`' || c == '#' || c == '\\';
    }

    private static void applySpan(SpannableStringBuilder out, Object span, int start) {
        if (out.length() > start) {
            out.setSpan(span, start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    /** 递归解析 s[start, end)，把带样式的文本追加到 out。 */
    private static void parseRange(String s, int start, int end, SpannableStringBuilder out) {
        int i = start;
        while (i < end) {
            char c = s.charAt(i);

            // 转义：\[ \* 等显示为字面字符
            if (c == '\\' && i + 1 < end && isSyntaxChar(s.charAt(i + 1))) {
                out.append(s.charAt(i + 1));
                i += 2;
                continue;
            }

            // **粗**
            if (c == '*' && i + 1 < end && s.charAt(i + 1) == '*') {
                int close = s.indexOf("**", i + 2);
                if (close > i + 2 && close + 2 <= end) {
                    int spanStart = out.length();
                    parseRange(s, i + 2, close, out);
                    applySpan(out, new StyleSpan(Typeface.BOLD), spanStart);
                    i = close + 2;
                    continue;
                }
            }

            // *斜*（跳过 ** 对，避免与粗体闭合混淆）
            if (c == '*') {
                int close = findItalicClose(s, i + 1, end);
                if (close > i + 1) {
                    int spanStart = out.length();
                    parseRange(s, i + 1, close, out);
                    applySpan(out, new StyleSpan(Typeface.ITALIC), spanStart);
                    i = close + 1;
                    continue;
                }
            }

            // `等宽`（内部按字面显示，不再解析样式，与 Markdown 一致）
            if (c == '`') {
                int close = s.indexOf('`', i + 1);
                if (close > i + 1 && close < end) {
                    int spanStart = out.length();
                    out.append(s, i + 1, close);
                    applySpan(out, new TypefaceSpan("monospace"), spanStart);
                    i = close + 1;
                    continue;
                }
            }

            // __下划线__（单个 _ 不处理，避免误伤 snake_case 之类的值）
            if (c == '_' && i + 1 < end && s.charAt(i + 1) == '_') {
                int close = s.indexOf("__", i + 2);
                if (close > i + 2 && close + 2 <= end) {
                    int spanStart = out.length();
                    parseRange(s, i + 2, close, out);
                    applySpan(out, new UnderlineSpan(), spanStart);
                    i = close + 2;
                    continue;
                }
            }

            // ~~删除线~~
            if (c == '~' && i + 1 < end && s.charAt(i + 1) == '~') {
                int close = s.indexOf("~~", i + 2);
                if (close > i + 2 && close + 2 <= end) {
                    int spanStart = out.length();
                    parseRange(s, i + 2, close, out);
                    applySpan(out, new StrikethroughSpan(), spanStart);
                    i = close + 2;
                    continue;
                }
            }

            // [文字](#HEX) 前景色；括号按深度配对，兼容 [[值]](#HEX)
            if (c == '[') {
                int closeBracket = findMatching(s, i, end, '[', ']');
                if (closeBracket > i) {
                    int[] suffix = parseColorSuffix(s, closeBracket + 1, end);
                    if (suffix != null) {
                        int spanStart = out.length();
                        parseRange(s, i + 1, closeBracket, out);
                        applySpan(out, new ForegroundColorSpan(suffix[0]), spanStart);
                        i = suffix[1];
                        continue;
                    }
                }
            }

            // {标签}(#HEX) 底色块
            if (c == '{') {
                int closeBrace = findMatching(s, i, end, '{', '}');
                if (closeBrace > i) {
                    int[] suffix = parseColorSuffix(s, closeBrace + 1, end);
                    if (suffix != null) {
                        int spanStart = out.length();
                        parseRange(s, i + 1, closeBrace, out);
                        applySpan(out, new BackgroundColorSpan(suffix[0]), spanStart);
                        // 底色够实才自动配对比字色；近透明的底色块保留默认字色
                        if (Color.alpha(suffix[0]) >= 128) {
                            applySpan(out, new ForegroundColorSpan(contrastColor(suffix[0])),
                                    spanStart);
                        }
                        i = suffix[1];
                        continue;
                    }
                }
            }

            out.append(c);
            i++;
        }
    }

    /** 找斜体闭合的单个 *，跳过 ** 粗体标记与转义字符。找不到返回 -1。 */
    private static int findItalicClose(String s, int from, int end) {
        for (int i = from; i < end; i++) {
            char c = s.charAt(i);
            if (c == '\\') {
                i++;
                continue;
            }
            if (c == '*') {
                if (i + 1 < end && s.charAt(i + 1) == '*') {
                    i++; // 跳过 ** 对
                    continue;
                }
                return i;
            }
        }
        return -1;
    }

    /** 从 openPos 处的开括号按深度找配对的闭括号（跳过转义），找不到返回 -1。 */
    private static int findMatching(String s, int openPos, int end, char open, char close) {
        int depth = 0;
        for (int i = openPos; i < end; i++) {
            char c = s.charAt(i);
            if (c == '\\') {
                i++;
                continue;
            }
            if (c == open) {
                depth++;
            } else if (c == close) {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    /**
     * 解析紧跟在闭括号后的 (#HEX) 后缀。
     * 成功返回 {颜色, 后缀结束位置}，失败返回 null。
     */
    private static int[] parseColorSuffix(String s, int pos, int end) {
        if (pos + 1 >= end || s.charAt(pos) != '(' || s.charAt(pos + 1) != '#') {
            return null;
        }
        int j = pos + 2;
        while (j < end && Character.digit(s.charAt(j), 16) >= 0) {
            j++;
        }
        int hexLen = j - (pos + 2);
        if (hexLen != 3 && hexLen != 4 && hexLen != 6 && hexLen != 8) {
            return null;
        }
        if (j >= end || s.charAt(j) != ')') {
            return null;
        }
        return new int[]{parseHexDigits(s.substring(pos + 2, j)), j + 1};
    }

    private static int contrastColor(int bg) {
        double lum = (0.299 * Color.red(bg) + 0.587 * Color.green(bg)
                + 0.114 * Color.blue(bg)) / 255.0;
        return lum > 0.6 ? Color.BLACK : Color.WHITE;
    }

    // ---------- 制表符分栏：补空格对齐 ----------

    private static float measure(CharSequence cs, TextPaint paint) {
        if (paint != null) {
            try {
                return Layout.getDesiredWidth(cs, paint);
            } catch (Throwable ignored) {
                // 落到字符宽度估算
            }
        }
        float w = 0;
        for (int i = 0; i < cs.length(); i++) {
            w += cs.charAt(i) > 0x2E7F ? 2f : 1f; // CJK 等宽字符按 2 计
        }
        return w;
    }

    /**
     * 把 \t 换成空格，使各行同一列左对齐。列宽取该列（后面还有列的）
     * 单元格的最大实测宽度，列间留约 0.7em 间隔。
     */
    private static void expandTabs(SpannableStringBuilder out, TextPaint paint) {
        String plain = out.toString();
        if (plain.indexOf('\t') < 0) return;

        // 按行、按 \t 切单元格，记录每格在 out 中的起止偏移与行尾 \t 偏移
        List<List<int[]>> lines = new ArrayList<>(); // 每行：单元格 [start, end)
        List<List<Integer>> lineTabs = new ArrayList<>(); // 每行：各 \t 偏移
        int lineStart = 0;
        for (int i = 0; i <= plain.length(); i++) {
            if (i == plain.length() || plain.charAt(i) == '\n') {
                List<int[]> cells = new ArrayList<>();
                List<Integer> tabs = new ArrayList<>();
                int cellStart = lineStart;
                for (int j = lineStart; j < i; j++) {
                    if (plain.charAt(j) == '\t') {
                        cells.add(new int[]{cellStart, j});
                        tabs.add(j);
                        cellStart = j + 1;
                    }
                }
                cells.add(new int[]{cellStart, i});
                lines.add(cells);
                lineTabs.add(tabs);
                lineStart = i + 1;
            }
        }

        int maxCols = 0;
        for (List<int[]> cells : lines) {
            maxCols = Math.max(maxCols, cells.size());
        }
        if (maxCols < 2) return;

        // 每列宽度：只统计后面还有列的单元格（末列不用对齐）
        float[] colWidth = new float[maxCols - 1];
        float[][] cellWidth = new float[lines.size()][];
        for (int li = 0; li < lines.size(); li++) {
            List<int[]> cells = lines.get(li);
            cellWidth[li] = new float[cells.size()];
            for (int ci = 0; ci < cells.size(); ci++) {
                int[] cell = cells.get(ci);
                float w = measure(out.subSequence(cell[0], cell[1]), paint);
                cellWidth[li][ci] = w;
                if (ci < cells.size() - 1) {
                    colWidth[ci] = Math.max(colWidth[ci], w);
                }
            }
        }

        float spaceWidth = measure(" ", paint);
        if (spaceWidth <= 0) spaceWidth = 1f;
        float gap = paint != null ? paint.getTextSize() * 0.7f : 2f;

        // 从后往前替换，避免偏移失效；空格不带样式（插入点在样式区间边缘外）
        List<int[]> replacements = new ArrayList<>(); // {tab偏移, 空格数}
        for (int li = 0; li < lines.size(); li++) {
            List<Integer> tabs = lineTabs.get(li);
            for (int ci = 0; ci < tabs.size(); ci++) {
                float need = colWidth[ci] + gap - cellWidth[li][ci];
                int spaces = Math.max(1, (int) Math.ceil(need / spaceWidth));
                spaces = Math.min(spaces, 40);
                replacements.add(new int[]{tabs.get(ci), spaces});
            }
        }
        for (int k = replacements.size() - 1; k >= 0; k--) {
            int offset = replacements.get(k)[0];
            int spaces = replacements.get(k)[1];
            StringBuilder sb = new StringBuilder(spaces);
            for (int s = 0; s < spaces; s++) sb.append(' ');
            out.replace(offset, offset + 1, sb.toString());
        }
    }
}
