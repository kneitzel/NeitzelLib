package de.neitzel.net.jmap.stalwart.management;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Parses scalar samples of the text exposition emitted by Stalwart 1.2.1. */
final class PrometheusText {
    private static final Pattern DECIMAL = Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?");
    private static final Pattern SAMPLE = Pattern.compile(
            "^([a-zA-Z_:][a-zA-Z0-9_:]*)(\\{(?:[^\\\"}]|\\\"(?:[^\\\"\\\\]|\\\\.)*\\\")*})?\\s+(\\S+)(?:\\s+([^#\\s]+))?(?:\\s+#.*)?$");

    private PrometheusText() { }

    static List<Map<String,Object>> read(String text) {
        var types = new HashMap<String,String>();
        var units = new HashMap<String,String>();
        var rows = new ArrayList<Map<String,Object>>();
        for (String raw : text.lines().toList()) {
            String line = raw.strip();
            if (line.isEmpty()) continue;
            if (line.startsWith("#")) {
                String[] meta = line.split("\\s+",4);
                if (meta.length == 4 && meta[1].equals("TYPE")) types.put(meta[2],meta[3]);
                if (meta.length == 4 && meta[1].equals("UNIT")) units.put(meta[2],meta[3]);
                continue;
            }
            var sample = SAMPLE.matcher(line);
            if (!sample.matches()) throw new IllegalArgumentException("Invalid Stalwart metric sample");
            String number = sample.group(3);
            if (!DECIMAL.matcher(number).matches() && !java.util.Set.of("+Inf","-Inf","Inf","NaN").contains(number)) {
                throw new IllegalArgumentException("Invalid Prometheus sample value");
            }
            if (sample.group(4) != null && !DECIMAL.matcher(sample.group(4)).matches()) {
                throw new IllegalArgumentException("Invalid Prometheus sample timestamp");
            }
            String name = sample.group(1);
            String family = name;
            if (!types.containsKey(name)) {
                for (String suffix : List.of("_bucket","_sum","_count","_total","_created")) {
                    if (name.endsWith(suffix) && types.containsKey(name.substring(0,name.length()-suffix.length()))) {
                        family = name.substring(0,name.length()-suffix.length());
                        break;
                    }
                }
            }
            var row = new LinkedHashMap<String,Object>();
            row.put("name",name);
            row.put("family",family);
            row.put("kind",types.getOrDefault(family,"untyped"));
            row.put("unit",units.get(family));
            row.put("value",sample.group(3));
            row.put("labels",sample.group(2));
            row.put("timestamp",sample.group(4));
            rows.add(row);
        }
        return rows;
    }
}
