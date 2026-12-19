package main.web.services.fitsense.planning.infrastructure.generation.ai;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import main.web.services.fitsense.shared.infrastructure.json.JsonSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * M3 (16/12/2026): la lista cerrada de claves que viajan a la IA.
 * <p>
 * Las rutas DECLARADAS por los records (por reflexion, con el mismo nombrado
 * que JsonSupport) tienen que ser EXACTAMENTE las de la lista. Un campo nuevo
 * en {@link PlanInputSnapshot} o {@link SessionFixInputSnapshot} rompe esta
 * prueba hasta que alguien lo anada a {@link AiInputAllowlist} conscientemente.
 */
@DisplayName("M3 · lista cerrada de claves enviadas a la IA")
class AiInputAllowlistTest {

    private final JsonSupport json = new JsonSupport();

    @Test
    @DisplayName("Generacion: la lista es exactamente lo que declara PlanInputSnapshot")
    void generacionCoincideConElRecord() {
        assertThat(new TreeSet<>(AiInputAllowlist.GENERACION))
                .containsExactlyElementsOf(rutasDeclaradas(PlanInputSnapshot.class));
    }

    @Test
    @DisplayName("Adaptacion: la lista es exactamente lo que declara SessionFixInputSnapshot")
    void adaptacionCoincideConElRecord() {
        assertThat(new TreeSet<>(AiInputAllowlist.ADAPTACION))
                .containsExactlyElementsOf(rutasDeclaradas(SessionFixInputSnapshot.class));
    }

    @Test
    @DisplayName("Ninguna lista admite el texto libre del perfil (goal_text, health_notes) ni identificadores")
    void sinTextoLibreNiIdentificadores() {
        for (var lista : List.of(AiInputAllowlist.GENERACION, AiInputAllowlist.ADAPTACION)) {
            for (var ruta : lista) {
                var hoja = ruta.substring(ruta.lastIndexOf('.') + 1).replace("[]", "");
                assertThat(AiInputAllowlist.CLAVES_PROHIBIDAS).as(ruta).doesNotContain(hoja);
            }
            assertThat(lista).filteredOn(r -> r.startsWith("user."))
                    .containsExactlyInAnyOrder("user.age", "user.biological_sex", "user.height_cm", "user.weight_kg",
                            "user.target_weight_kg", "user.fitness_level", "user.goal_type", "user.equipment_codes");
            assertThat(lista).as("las restricciones de seguridad siguen viajando").contains("safety_notes");
        }
    }

    @Test
    @DisplayName("El snapshot de referencia serializado pasa la lista, y su proyeccion de adaptacion tambien")
    void elSnapshotRealPasa() {
        var full = PlanInputSnapshotFixture.snapshot();
        var gen = json.write(full);
        assertThat(AiInputAllowlist.rutasNoPermitidas(gen, AiInputAllowlist.GENERACION)).isEmpty();
        var fix = json.write(SessionFixInputSnapshot.of(full));
        assertThat(AiInputAllowlist.rutasNoPermitidas(fix, AiInputAllowlist.ADAPTACION)).isEmpty();
        assertThat(gen).doesNotContain("goal_text").doesNotContain("health_notes");
        assertThat(fix).doesNotContain("goal_text").doesNotContain("health_notes");
    }

    @Test
    @DisplayName("Una clave desconocida o el texto libre a cualquier profundidad: se rechaza sin mostrar el valor")
    void rechazaLoQueNoEstaEnLaLista() {
        var conNotas = "{\"user\":{\"age\":30,\"health_notes\":\"VALOR-PRIVADO\"}}";
        assertThatThrownBy(() -> AiInputAllowlist.exigir(conNotas, AiInputAllowlist.GENERACION))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("user.health_notes")
                .hasMessageNotContaining("VALOR-PRIVADO");
        assertThat(AiInputAllowlist.rutasNoPermitidas("{\"goal_text\":\"x\"}", AiInputAllowlist.GENERACION))
                .containsExactly("goal_text");
        assertThat(AiInputAllowlist.rutasNoPermitidas(
                "{\"available_exercises\":[{\"exercise_id\":1,\"nota\":\"x\"}]}", AiInputAllowlist.GENERACION))
                .containsExactly("available_exercises[].nota");
        // Una clave prohibida tampoco pasa escondida como clave de un mapa de codigos.
        assertThat(AiInputAllowlist.rutasNoPermitidas(
                "{\"previous_week\":{\"body_part_distribution\":{\"BACK\":1,\"health_notes\":2}}}",
                AiInputAllowlist.GENERACION)).containsExactly("previous_week.body_part_distribution.health_notes");
        // La adaptacion es mas estrecha que la generacion: no lleva historial.
        assertThat(AiInputAllowlist.rutasNoPermitidas("{\"previous_week\":{}}", AiInputAllowlist.ADAPTACION))
                .containsExactly("previous_week");
    }

    @Test
    @DisplayName("Un input_snapshot anterior a M1 se copia sin goal_text ni health_notes; uno nuevo, intacto")
    void depuraSnapshotsHistoricos() {
        var antiguo = "{\"schema_version\":\"GEN-IN-1.13\",\"user\":{\"age\":30,\"weight_kg\":72.50,"
                + "\"goal_type\":\"GAIN_MUSCLE\",\"goal_text\":\"OBJ-PRIV\",\"health_notes\":\"NOTA-PRIV\","
                + "\"equipment_codes\":[\"band\"]},\"safety_notes\":null}";
        var depurado = AiInputAllowlist.sinTextoLibreDelPerfil(antiguo);
        assertThat(depurado).doesNotContain("OBJ-PRIV").doesNotContain("NOTA-PRIV")
                .doesNotContain("goal_text").doesNotContain("health_notes")
                .contains("\"weight_kg\":72.50").contains("\"goal_type\":\"GAIN_MUSCLE\"")
                .contains("\"schema_version\":\"GEN-IN-1.13\"");
        assertThat(depurado).contains("\"age\":30").contains("\"equipment_codes\":[\"band\"]");
        var nuevo = json.write(PlanInputSnapshotFixture.snapshot());
        assertThat(AiInputAllowlist.sinTextoLibreDelPerfil(nuevo)).isSameAs(nuevo);
        assertThat(AiInputAllowlist.sinTextoLibreDelPerfil(null)).isNull();
    }

    @Test
    @DisplayName("safety_notes se conserva y solo puede ser una combinacion de frases fijas (256 combinaciones)")
    void safetyNotesSonLiteralesFijos() {
        var frases = List.of(
                "El participante tiene restricciones de seguridad. ",
                "Evita cualquier movimiento explosivo o de impacto, aunque el ejercicio lo permita. ",
                "Evita cargar peso sobre la columna y el cuello. ",
                "Evita las posiciones con la cabeza por debajo del corazon. ",
                "Evita apoyar las rodillas en el suelo. ",
                "Evita suspenderse de una barra. ",
                "Evita llevar los brazos por encima de la cabeza. ",
                "Evita ejercicios que obliguen a bajar al suelo y levantarse. ",
                "Prefiere rangos de movimiento moderados y progresion conservadora.");
        int conTexto = 0;
        for (int m = 0; m < 256; m++) {
            var perfil = new main.web.services.fitsense.planning.domain.model.valueobjects.SafetyProfile(
                    (m & 1) != 0, (m & 2) != 0, (m & 4) != 0, (m & 8) != 0,
                    (m & 16) != 0, (m & 32) != 0, (m & 64) != 0, (m & 128) != 0);
            var texto = perfil.describe();
            if (texto == null) continue;
            conTexto++;
            var resto = texto;
            for (var f : frases) resto = resto.replace(f, "");
            assertThat(resto).as("texto fuera de las frases fijas con la mascara %d: %s", m, texto).isEmpty();
        }
        assertThat(conTexto).as("las restricciones siguen produciendo safety_notes").isPositive();
    }

    @Test
    @DisplayName("Los mapas de codigos admiten cualquier clave de codigo y sus valores")
    void mapasDeCodigos() {
        assertThat(AiInputAllowlist.rutasNoPermitidas(
                "{\"constraints\":{\"capacidades\":{\"candidatos_escasos\":{\"STRENGTH\":[1,2]},"
                        + "\"no_factibles\":{\"POWER\":\"sin candidatos\"}}}}",
                AiInputAllowlist.GENERACION)).isEmpty();
    }

    private static final PropertyNamingStrategies.SnakeCaseStrategy SNAKE = new PropertyNamingStrategies.SnakeCaseStrategy();

    /** Las rutas que los records DECLARAN, con el mismo nombrado que JsonSupport (snake_case o @JsonProperty). */
    static Set<String> rutasDeclaradas(Class<?> raiz) {
        var out = new TreeSet<String>();
        recorrer(raiz, "", out);
        return out;
    }

    private static void recorrer(Class<?> record, String prefijo, Set<String> out) {
        for (RecordComponent c : record.getRecordComponents()) {
            if (c.isAnnotationPresent(JsonIgnore.class) || c.getAccessor().isAnnotationPresent(JsonIgnore.class)) {
                continue;
            }
            var jp = c.getAnnotation(JsonProperty.class);
            if (jp == null) {
                var acc = c.getAccessor().getAnnotation(JsonProperty.class);
                jp = acc;
            }
            var nombre = jp != null && !jp.value().isEmpty() ? jp.value() : SNAKE.translate(c.getName());
            var ruta = prefijo.isEmpty() ? nombre : prefijo + "." + nombre;
            out.add(ruta);
            tipo(c.getGenericType(), ruta, out);
        }
    }

    private static void tipo(Type t, String ruta, Set<String> out) {
        if (t instanceof Class<?> k) {
            if (k.isRecord()) recorrer(k, ruta, out);
            return;
        }
        if (t instanceof ParameterizedType p) {
            var raw = (Class<?>) p.getRawType();
            if (List.class.isAssignableFrom(raw)) {
                var arg = p.getActualTypeArguments()[0];
                if (arg instanceof Class<?> k && k.isRecord()) recorrer(k, ruta + "[]", out);
            } else if (Map.class.isAssignableFrom(raw)) {
                out.add(ruta + ".*");
                tipo(p.getActualTypeArguments()[1], ruta + ".*", out);
            }
        }
    }
}
