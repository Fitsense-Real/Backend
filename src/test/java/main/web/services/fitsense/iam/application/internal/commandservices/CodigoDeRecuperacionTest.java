package main.web.services.fitsense.iam.application.internal.commandservices;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Codigo de recuperacion: copiable entero, sin perder entropia")
class CodigoDeRecuperacionTest {

    /** El contrato publicado con Mobile y Landing: 43 caracteres del alfabeto base64url. */
    static final Pattern CONTRATO = Pattern.compile("[A-Za-z0-9_-]{43}");

    @Test
    @DisplayName("43 caracteres alfanumericos, sin '-' ni '_', dentro del contrato y sin repetirse")
    void formato() {
        var vistos = new HashSet<String>();
        int[] porSimbolo = new int[128];
        for (int i = 0; i < 20_000; i++) {
            var c = PasswordResetService.nuevoCodigo();
            assertTrue(CONTRATO.matcher(c).matches(), c);
            assertTrue(c.chars().allMatch(Character::isLetterOrDigit), "sin separadores de palabra: " + c);
            assertTrue(vistos.add(c), "repetido");
            c.chars().forEach(ch -> porSimbolo[ch]++);
        }
        // Uniforme: 20 000 x 43 / 62 = 13 871 por simbolo; ninguno se aparta un 5 % (unas 6 desviaciones tipicas).
        for (char s : PasswordResetService.ALFABETO.toCharArray())
            assertEquals(13_871, porSimbolo[s], 700, "simbolo " + s);
    }

    @Test
    @DisplayName("la entropia no baja de los 256 bits de antes")
    void entropia() {
        double bits = PasswordResetService.LONGITUD * Math.log(PasswordResetService.ALFABETO.length()) / Math.log(2);
        assertTrue(bits >= 256.0, "bits = " + bits);
        assertEquals(62, PasswordResetService.ALFABETO.chars().distinct().count());
    }

    @Test
    @DisplayName("los espacios y saltos de linea copiados con el codigo no lo cambian; nada mas se altera")
    void espacios() {
        var c = PasswordResetService.nuevoCodigo();
        var partido = "  " + c.substring(0, 15) + "\r\n" + c.substring(15, 30) + "\u00A0" + c.substring(30) + "\t\n";
        assertEquals(c, PasswordResetService.sinEspacios(partido));
        assertEquals(PasswordResetService.sha256(c), PasswordResetService.sha256(PasswordResetService.sinEspacios(partido)));
        assertEquals("aB-_9", PasswordResetService.sinEspacios("aB-_9"), "los codigos base64url ya emitidos siguen igual");
        assertNotEquals(c, PasswordResetService.sinEspacios(c.toLowerCase()), "mayusculas y minusculas cuentan");
    }
}
