package com.maplecfo.automation.limits;

import com.maplecfo.domain.Money;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * F15 bot: reads the CRA "MP, DB, RRSP, DPSP, ALDA, TFSA limits, YMPE and the YAMPE" page and pulls out the
 * RRSP dollar limit and TFSA limit for each year. It finds the columns by their headings, table by table, so a
 * reordered table, or limits split over several tables (as on the page since late 2026), still work; if the
 * headings are not found it returns nothing rather than guessing.
 */
public class CraLimitsScraper {

    public static final String CRA_URL = "https://www.canada.ca/en/revenue-agency/services/tax/"
            + "registered-plans-administrators/pspa/mp-rrsp-dpsp-tfsa-limits-ympe.html";

    public record Scraped(Map<Integer, Money> tfsa, Map<Integer, Money> rrsp) {
        public boolean isEmpty() {
            return tfsa.isEmpty() && rrsp.isEmpty();
        }
    }

    private static final Pattern TABLE = Pattern.compile("<table[^>]*>(.*?)</table>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern ROW = Pattern.compile("<tr[^>]*>(.*?)</tr>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern CELL = Pattern.compile("<t[hd][^>]*>(.*?)</t[hd]>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern MONEY = Pattern.compile("\\$?\\s*([0-9][0-9,]*(?:\\.[0-9]{2})?)");

    /**
     * Reads every table on the page on its own, so both layouts work: the older single table with all the
     * limits, and the newer page with one table for MP/DB/RRSP/DPSP/YMPE/YAMPE and another for TFSA/ALDA.
     */
    public Scraped parse(String html) {
        Map<Integer, Money> tfsa = new TreeMap<>();
        Map<Integer, Money> rrsp = new TreeMap<>();
        List<String> tables = new ArrayList<>();
        Matcher t = TABLE.matcher(html);
        while (t.find()) {
            tables.add(t.group(1));
        }
        if (tables.isEmpty()) {
            tables.add(html); // rows without a <table> around them: read them as one table
        }
        for (String table : tables) {
            parseTable(table, tfsa, rrsp);
        }
        return new Scraped(tfsa, rrsp);
    }

    private static void parseTable(String tableHtml, Map<Integer, Money> tfsa, Map<Integer, Money> rrsp) {
        int tfsaCol = -1;
        int rrspCol = -1;
        Matcher rows = ROW.matcher(tableHtml);
        while (rows.find()) {
            List<String> cells = cells(rows.group(1));
            if (cells.isEmpty()) continue;
            Integer year = year(cells.get(0));
            if (year == null) {
                // a heading row (or a notes row): look for the columns we need, keep any found earlier
                int t = column(cells, "TFSA");
                int r = column(cells, "RRSP");
                if (t >= 0) tfsaCol = t;
                if (r >= 0) rrspCol = r;
                continue;
            }
            money(cells, tfsaCol).ifPresent(m -> tfsa.put(year, m));
            money(cells, rrspCol).ifPresent(m -> rrsp.put(year, m));
        }
    }

    /** The column whose heading names the plan, preferring its dollar limit; -1 when there is none. */
    private static int column(List<String> cells, String plan) {
        int found = -1;
        for (int i = 0; i < cells.size(); i++) {
            String c = cells.get(i).toUpperCase();
            if (!c.contains(plan)) continue;
            if (c.contains("DOLLAR")) return i;
            if (found < 0) found = i;
        }
        return found;
    }

    private static List<String> cells(String rowHtml) {
        List<String> out = new ArrayList<>();
        Matcher m = CELL.matcher(rowHtml);
        while (m.find()) {
            out.add(m.group(1).replaceAll("<[^>]+>", " ").replace("&nbsp;", " ").replace("&#36;", "$")
                    .replaceAll("\\s+", " ").trim());
        }
        return out;
    }

    private static Integer year(String cell) {
        Matcher m = Pattern.compile("^(20\\d{2})\\b").matcher(cell);
        return m.find() ? Integer.parseInt(m.group(1)) : null;
    }

    private static java.util.Optional<Money> money(List<String> cells, int col) {
        if (col < 0 || col >= cells.size()) return java.util.Optional.empty();
        Matcher m = MONEY.matcher(cells.get(col));
        if (!m.find()) return java.util.Optional.empty();
        try {
            BigDecimal v = new BigDecimal(m.group(1).replace(",", ""));
            return v.signum() > 0 ? java.util.Optional.of(Money.of(v)) : java.util.Optional.empty();
        } catch (NumberFormatException e) {
            return java.util.Optional.empty();
        }
    }
}
