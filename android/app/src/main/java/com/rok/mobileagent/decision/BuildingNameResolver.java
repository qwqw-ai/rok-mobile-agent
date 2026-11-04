package com.rok.mobileagent.decision;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Identity comes from the game's visible title, not a similar building sprite.
 * Fail closed: a header mentioning two buildings is NOT an identity observation.
 * No dependencies on Android; rules are covered by JVM tests.
 */
public final class BuildingNameResolver {
    private BuildingNameResolver() {}

    private static final String PREFIX="(?:(?:level|lvl|lv|уровень|ур)\\s*\\d+\\s*)?";
    private static final String SUFFIX="(?:\\s*(?:level|lvl|lv|уровень|ур)\\s*\\d+|\\s+\\d+)?";
    private static final Pattern TOWNHALL=Pattern.compile(
        "^"+PREFIX+"(?:ратуша|city hall|town hall)"+SUFFIX+"$",
        Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    private static final Pattern TAVERN=Pattern.compile(
        "^"+PREFIX+"(?:таверна|tavern)"+SUFFIX+"$",
        Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);

    public static String resolve(String rawOcr) {
        if(rawOcr==null || rawOcr.length()>4096)return null;
        String found=null;
        for(String rawLine:rawOcr.split("[\\r\\n]+")) {
            String line=normalize(rawLine);
            if(line.isEmpty())continue;
            String current=TOWNHALL.matcher(line).matches()?"townhall":
                    TAVERN.matcher(line).matches()?"tavern":null;
            if(current==null)continue;
            if(found!=null&&!found.equals(current))return null;
            found=current;
        }
        return found;
    }

    private static String normalize(String s) {
        String line=Normalizer.normalize(s,Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT)
                .replace('ё','е')
                .replaceAll("[^\\p{L}\\p{N}]+"," ").trim()
                .replaceAll("\\s+"," ");
        return line;
    }
}
