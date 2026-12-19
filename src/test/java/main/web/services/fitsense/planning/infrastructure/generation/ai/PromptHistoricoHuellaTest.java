package main.web.services.fitsense.planning.infrastructure.generation.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

import static main.web.services.fitsense.planning.infrastructure.generation.ai.SessionFixPromptV2Test.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Rediseno R/R' (P-A1, P-A2): CON LA POLITICA HISTORICA EL PROMPT DE ADAPTACION NO CAMBIA NI UN BYTE. Las huellas
 * se tomaron del codigo de {@code be825f9} (antes de tocar el prompt) para los seis escenarios de referencia (U03,
 * U04, U08, U09, U18, U19) y las tres versiones del prompt (v1, v2, v2.1). Cualquier cambio de texto con la politica
 * historica rompe esta prueba.
 */
@DisplayName("Rediseno: con la politica historica el prompt de adaptacion es identico byte a byte")
class PromptHistoricoHuellaTest {

    static final SessionFixPromptBuilder V21 = new SessionFixPromptBuilder(JSON, "v2.1");

    static Map<String, String> huellas() {
        return huellas(t -> t);
    }

    /**
     * M1 (FIX-IN-1.1): deshace en el texto NUEVO exactamente lo que cambio M1 -las dos claves de texto libre que
     * viajaban en {@code user} y la version de la proyeccion-. Si con eso salen las huellas de la base, el prompt de
     * adaptacion no cambio en nada mas: ni reglas, ni orden, ni datos.
     */
    static String comoAntesDeM1(String texto) {
        var conClaves = texto.replace("\"goal_type\":\"GAIN_MUSCLE\",\"equipment_codes\"",
                "\"goal_type\":\"GAIN_MUSCLE\",\"goal_text\":\"ganar musculo\",\"health_notes\":null,"
                        + "\"equipment_codes\"");
        if (conClaves.equals(texto))
            throw new AssertionError("el bloque user no tiene la forma esperada; revisar la reconstruccion");
        return conClaves.replace("\"schema_version\":\"FIX-IN-1.1\"", "\"schema_version\":\"FIX-IN-1.0\"");
    }

    static Map<String, String> huellas(java.util.function.UnaryOperator<String> transformar) {
        var m = new LinkedHashMap<String, String>();
        var escenarios = new LinkedHashMap<String, Escenario>();
        escenarios.put("U03", u03());
        escenarios.put("U04", u04());
        escenarios.put("U08", u08());
        escenarios.put("U09", u09());
        escenarios.put("U18", u18());
        escenarios.put("U19", u19());
        for (var e : escenarios.entrySet()) {
            m.put(e.getKey() + "/v1", sha(transformar.apply(texto(V1, e.getValue(), AiRetryFeedback.none()))));
            m.put(e.getKey() + "/v2", sha(transformar.apply(texto(V2, e.getValue(), AiRetryFeedback.none()))));
            m.put(e.getKey() + "/v2.1", sha(transformar.apply(texto(V21, e.getValue(), AiRetryFeedback.none()))));
        }
        return m;
    }

    static String sha(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(s.getBytes(StandardCharsets.UTF_8))).substring(0, 16);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Huellas de be825f9 (base del rediseno). */
    static final Map<String, String> ESPERADAS = Map.ofEntries(
            Map.entry("U03/v1", "882c439b22014199"), Map.entry("U03/v2", "c8eed09f1e45ab5f"),
            Map.entry("U03/v2.1", "4ca9025ce3ade719"), Map.entry("U04/v1", "ef6d44186dec7304"),
            Map.entry("U04/v2", "ce7f84c6e14013d7"), Map.entry("U04/v2.1", "1a907998d578aedc"),
            Map.entry("U08/v1", "05b17eb1272e0ce1"), Map.entry("U08/v2", "b2e481f7e496c3ac"),
            Map.entry("U08/v2.1", "cf111823fd45a044"), Map.entry("U09/v1", "f0d4e37ea9eb18dd"),
            Map.entry("U09/v2", "fc8856188d90ef57"), Map.entry("U09/v2.1", "a461a3bd475e4a6a"),
            Map.entry("U18/v1", "be3e3c1f466c9669"), Map.entry("U18/v2", "fab647261afceb04"),
            Map.entry("U18/v2.1", "397970274bfd8809"), Map.entry("U19/v1", "56db2c020617ceea"),
            Map.entry("U19/v2", "2f231663c39eec21"), Map.entry("U19/v2.1", "27b6597fcd5f1c9c"));

    /** Huellas tras M1 (16/12/2026, FIX-IN-1.1): el mismo prompt sin goal_text ni health_notes en {@code user}. */
    static final Map<String, String> ESPERADAS_M1 = Map.ofEntries(
            Map.entry("U03/v1", "17166c91e5f17a55"), Map.entry("U03/v2", "0856de02007ffecc"),
            Map.entry("U03/v2.1", "e434f001636b5251"), Map.entry("U04/v1", "00d0e610f999d23f"),
            Map.entry("U04/v2", "1487e14a9379d361"), Map.entry("U04/v2.1", "8fdd1f79e8700cc7"),
            Map.entry("U08/v1", "24317dfd900733b6"), Map.entry("U08/v2", "f927c19833e7694d"),
            Map.entry("U08/v2.1", "86bb3f54ff1e393b"), Map.entry("U09/v1", "cbfe8f4f4dfa79b9"),
            Map.entry("U09/v2", "2458e8595eee732d"), Map.entry("U09/v2.1", "df3e0c05b4ebec0c"),
            Map.entry("U18/v1", "1e3319ffab2816b9"), Map.entry("U18/v2", "fd80be86d692185f"),
            Map.entry("U18/v2.1", "5bb7bcdb8b68f211"), Map.entry("U19/v1", "02448ad7a86b64ae"),
            Map.entry("U19/v2", "611067ec73a0aa87"), Map.entry("U19/v2.1", "ff5c412a47098d15"));

    @Test
    @DisplayName("las 18 huellas (6 escenarios x 3 versiones) coinciden con las de la base al deshacer solo M1")
    void identico() {
        assertEquals(ESPERADAS, huellas(PromptHistoricoHuellaTest::comoAntesDeM1));
    }

    @Test
    @DisplayName("M1: las 18 huellas actuales (sin texto libre del perfil) quedan fijadas")
    void identicoTrasM1() {
        var h = huellas();
        h.forEach((k, v) -> System.out.println("HUELLA " + k + " " + v));
        assertEquals(ESPERADAS_M1, h);
    }
}
