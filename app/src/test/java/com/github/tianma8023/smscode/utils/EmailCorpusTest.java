package com.github.tianma8023.smscode.utils;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;

/** 用各种写法的虚构信件检查 EmailCodeParser，改动评分时可以看出影响了哪些信 */
public class EmailCorpusTest {

    @Test
    public void recognizesVariousEmails() throws IOException {
        StringBuilder changes = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                getClass().getResourceAsStream("/emails.tsv"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("#")) {
                    continue;
                }
                String[] parts = line.split("\t");
                // Gmail 的通知通常把内文的换行变成空格，两种都要能认
                String lines = parts[3].replace("\\n", "\n");
                check(changes, parts, lines);
                int body = lines.indexOf('\n') + 1;
                check(changes, parts, lines.substring(0, body) + lines.substring(body).replace('\n', ' '));
            }
        }
        assertEquals("", changes.toString());
    }

    private static void check(StringBuilder changes, String[] parts, String content) {
        EmailCodeParser.Result result = EmailCodeParser.find(parts[2],
                EmailCodeParser.normalize(parts[2] + "\n" + content));
        String code = parts[1].replaceAll("[ -]", "");
        boolean expected = parts[0].equals("-") ? !result.certain
                : result.code.equals(code) && (result.certain || parts[0].equals("?"));
        if (!expected) {
            changes.append(result.code).append(result.certain ? " + " : " ? ").append(content).append('\n');
        }
    }
}
