package com.itfb.dhwanitts;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class TextNormalizer {
    private static final String[] MO_EN = {"January","February","March","April","May","June","July","August","September","October","November","December"};
    private static final String[] MO_HI = {"जनवरी","फरवरी","मार्च","अप्रैल","मई","जून","जुलाई","अगस्त","सितंबर","अक्टूबर","नवंबर","दिसंबर"};
    private static final Pattern URL_P = Pattern.compile("(?i)https?://(?:www\\.)?([a-z0-9.-]+)(?:/[^\\s]*)?");
    private static final Pattern EMAIL_P = Pattern.compile("([A-Za-z0-9._%+-]+)@([A-Za-z0-9.-]+)\\.([A-Za-z]{2,})");
    private static final Pattern DATE_P = Pattern.compile("\\b(\\d{1,2})[/-](\\d{1,2})[/-](\\d{2,4})\\b");
    private static final Pattern TIME_P = Pattern.compile("\\b(\\d{1,2}):(\\d{2})(?:\\s*(?i)(am|pm))?\\b");
    private static final Pattern OTP_P = Pattern.compile("(?i)\\b(otp|o t p|code|pin|cvv|verification\\s+code|ओटीपी)\\b\\s*(?:is|:|-|है)?\\s*(\\d{4,8})\\b");
    private static final Pattern PH_P = Pattern.compile("(?<!\\d)(\\+91[\\s-]?)?([6-9]\\d{9})(?!\\d)");
    private static final Pattern UNIT_P = Pattern.compile("(?i)(\\d+(?:\\.\\d+)?)\\s*(km|kg|gm|cm|mm|mb|gb|kb|tb|khz|mhz|ghz|hz|mbps|hrs|hr|mins|min|secs|sec)\\b");

    private static String spaceDigits(String d) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length(); i++) {
            if (i > 0) sb.append(i == 5 && d.length() == 10 ? ", " : " ");
            sb.append(d.charAt(i));
        }
        return sb.toString();
    }

    public static String normalize(String text, boolean hi) {
        if (text == null || text.isEmpty()) return "";
        String s = text.replaceAll("[\u200B\u200E\u200F\uFEFF\u00AD]", "");
        for (int i = 0; i < 3; i++) s = s.replaceAll("(\\d),(\\d{2,3})(?=[,\\D]|$)", "$1$2");

        Matcher m = URL_P.matcher(s); StringBuffer sb = new StringBuffer();
        while (m.find()) m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1).replace(".", hi ? " डॉट " : " dot ")));
        m.appendTail(sb); s = sb.toString();

        s = EMAIL_P.matcher(s).replaceAll(hi ? "$1 ऐट $2 डॉट $3" : "$1 at $2 dot $3");

        m = DATE_P.matcher(s); sb = new StringBuffer();
        while (m.find()) {
            int d = Integer.parseInt(m.group(1)), mo = Integer.parseInt(m.group(2));
            String r = (d >= 1 && d <= 31 && mo >= 1 && mo <= 12) ? (d + " " + (hi ? MO_HI : MO_EN)[mo - 1] + " " + m.group(3)) : m.group();
            m.appendReplacement(sb, Matcher.quoteReplacement(r));
        }
        m.appendTail(sb); s = sb.toString();

        m = TIME_P.matcher(s); sb = new StringBuffer();
        while (m.find()) {
            int h = Integer.parseInt(m.group(1)), mn = Integer.parseInt(m.group(2));
            String ap = m.group(3), r = m.group();
            if (h <= 23 && mn <= 59) {
                if (hi) r = (mn == 0 ? h + " बजे" : h + " बजकर " + mn + " मिनट") + (ap != null ? " " + ap.toUpperCase(Locale.ROOT) : "");
                else r = h + (mn == 0 ? "" : (mn < 10 ? " oh " + mn : " " + mn)) + (ap != null ? " " + ap.toUpperCase(Locale.ROOT) : "");
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(r));
        }
        m.appendTail(sb); s = sb.toString();

        m = OTP_P.matcher(s); sb = new StringBuffer();
        while (m.find()) m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1) + " " + spaceDigits(m.group(2))));
        m.appendTail(sb); s = sb.toString();

        m = PH_P.matcher(s); sb = new StringBuffer();
        while (m.find()) {
            String pre = m.group(1) != null ? (hi ? "प्लस 9 1, " : "plus 9 1, ") : "";
            m.appendReplacement(sb, Matcher.quoteReplacement(pre + spaceDigits(m.group(2))));
        }
        m.appendTail(sb); s = sb.toString();

        s = s.replaceAll("₹\\s*(\\d+(?:\\.\\d+)?)", hi ? "$1 रुपये " : "$1 rupees ")
             .replaceAll("(?i)\\b(?:rs\\.?|inr)\\s*(\\d+(?:\\.\\d+)?)", hi ? "$1 रुपये " : "$1 rupees ")
             .replaceAll("\\$\\s*(\\d+(?:\\.\\d+)?)", hi ? "$1 डॉलर " : "$1 dollars ")
             .replace("₹", hi ? " रुपये " : " rupees ")
             .replaceAll("(\\d+(?:\\.\\d+)?)\\s*%", hi ? "$1 प्रतिशत " : "$1 percent ")
             .replace("%", hi ? " प्रतिशत " : " percent ")
             .replace("°C", hi ? " डिग्री सेल्सियस " : " degrees Celsius ");

        m = UNIT_P.matcher(s); sb = new StringBuffer();
        while (m.find()) {
            String u = m.group(2).toLowerCase(Locale.ROOT), w = u;
            if (u.equals("km")) w = hi ? "किलोमीटर" : "kilometers";
            else if (u.equals("kg")) w = hi ? "किलोग्राम" : "kilograms";
            else if (u.equals("gm")) w = hi ? "ग्राम" : "grams";
            else if (u.equals("cm")) w = hi ? "सेंटीमीटर" : "centimeters";
            else if (u.equals("mm")) w = hi ? "मिलीमीटर" : "millimeters";
            else if (u.equals("mb")) w = "megabytes";
            else if (u.equals("gb")) w = "gigabytes";
            else if (u.equals("kb")) w = "kilobytes";
            else if (u.equals("tb")) w = "terabytes";
            else if (u.equals("khz")) w = "kilohertz";
            else if (u.equals("mhz")) w = "megahertz";
            else if (u.equals("ghz")) w = "gigahertz";
            else if (u.equals("hz")) w = "hertz";
            else if (u.equals("mbps")) w = "M B P S";
            else if (u.startsWith("hr")) w = hi ? "घंटे" : "hours";
            else if (u.startsWith("min")) w = hi ? "मिनट" : "minutes";
            else if (u.startsWith("sec")) w = hi ? "सेकंड" : "seconds";
            m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1) + " " + w));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
