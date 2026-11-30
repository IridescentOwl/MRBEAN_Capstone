package org.mrbean.engine;

import org.junit.Test;
import static org.junit.Assert.*;

/** Integration E1: the API's JSON must stay valid for any SOS help text or decrypted payload. */
public class MeshApiTest {
    @Test public void jsonEscapesQuotesControlsAndNull() {
        assertEquals("\"a\\\"b\\\\c\\n\\t\\u0001\\u2028\"",MeshApi.quote("a\"b\\c\n\t\u0001 "));
        assertEquals("\"x\":null",MeshApi.pair("x",null)); assertEquals("{\"rescuer\":true}",MeshApi.object("rescuer",true)); assertEquals("\"n\":512",MeshApi.number("n",512));
        assertEquals("\"plain é ✓\"",MeshApi.quote("plain é ✓"));
    }
}
