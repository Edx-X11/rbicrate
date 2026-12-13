package xyz.etworks.rbicrate;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrateJsonTest {

    @Test
    void parsesEveryType() {
        Object v = CrateJson.parse("""
                {"s":"a\\"b\\\\c\\n\\u00e9\\ud83c\\udf39","i":42,"neg":-7,"big":123456789012345678901234567890,
                 "d":1.5e3,"t":true,"f":false,"n":null,"a":[1,[2,{}]],"o":{}}""");
        Map<?, ?> m = (Map<?, ?>) v;
        assertEquals("a\"b\\c\né🌹", m.get("s"));
        assertEquals(42L, m.get("i"));
        assertEquals(-7L, m.get("neg"));
        assertEquals(new BigInteger("123456789012345678901234567890"), m.get("big"));
        assertEquals(new BigDecimal("1.5e3"), m.get("d"));
        assertEquals(Boolean.TRUE, m.get("t"));
        assertNull(m.get("n"));
        assertTrue(m.containsKey("n"));
        assertEquals(List.of(1L, List.of(2L, Map.of())), m.get("a"));
    }

    @Test
    void keepsKeyOrder() {
        Map<?, ?> m = (Map<?, ?>) CrateJson.parse("{\"z\":1,\"a\":2,\"m\":3}");
        assertEquals(List.of("z", "a", "m"), List.copyOf(m.keySet()));
    }

    @Test
    void rejectsBadJson() {
        for (String bad : List.of("", "{", "[1,]", "{\"a\":1,}", "{\"a\":1 \"b\":2}", "{\"a\":1,\"a\":2}", "01", "1.",
                "-", "\"\\x\"", "\"tab\there\"", "{a:1}", "// c\n1", "nul", "[1] 2", "\uFEFF{}", "1e", "\"\\u12\"")) {
            assertThrows(CrateJson.JsonException.class, () -> CrateJson.parse(bad), bad);
        }
    }

    @Test
    void refusesDeepNesting() {
        String deep = "[".repeat(CrateJson.MAX_DEPTH + 2) + "]".repeat(CrateJson.MAX_DEPTH + 2);
        assertThrows(CrateJson.JsonException.class, () -> CrateJson.parse(deep));
    }

    @Test
    void writesAndReadsBack() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", "Ros\u00e9 \"quoted\"\n\u0001");
        m.put("n", 12L);
        m.put("tags", List.of("a", "b"));
        m.put("nested", Map.of("x", List.of(Map.of("y", true))));
        m.put("nothing", null);
        String text = CrateJson.write(m);
        assertTrue(text.endsWith("}\n"));
        assertTrue(text.contains("\\u0001"));
        assertEquals(m, CrateJson.parse(text));
        assertEquals(m, CrateJson.parse(CrateJson.writeCompact(m)));
    }
}
