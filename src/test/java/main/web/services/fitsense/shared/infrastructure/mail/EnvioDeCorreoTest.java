package main.web.services.fitsense.shared.infrastructure.mail;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Cola de envio con el transporte Resend REAL contra un servidor HTTP local que imita a Resend (sin red, sin creditos).
 * Como mucho dos intentos, el segundo solo ante fallos pasajeros y con la MISMA Idempotency-Key; el estado final
 * queda en el log sin destinatario, sin codigo y sin clave.
 */
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("Correo · reintentos acotados, sin duplicados y log seguro (Resend simulado)")
class EnvioDeCorreoTest {

    static final String CLAVE = "re_clave_sintetica_que_no_debe_salir_en_logs";
    static final String CODIGO = "CODIGO_secreto_43_caracteres_de_ejemplo-xyz";
    static final String PARA = "persona@pruebas.invalid";

    HttpServer servidor;
    final ConcurrentLinkedQueue<Object> guion = new ConcurrentLinkedQueue<>();
    final List<String> claves = new CopyOnWriteArrayList<>();
    EnvioDeCorreo envio;

    @BeforeEach
    void arrancar() throws Exception {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        servidor.createContext("/emails", ex -> {
            ex.getRequestBody().readAllBytes();
            claves.add(ex.getRequestHeaders().getFirst("Idempotency-Key"));
            Object paso = guion.poll();
            if ("corta".equals(paso)) {
                ex.close();
                return;
            }
            if ("tarda".equals(paso)) {
                try {
                    Thread.sleep(2500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                paso = 200;
            }
            int estado = paso == null ? 200 : (Integer) paso;
            byte[] r = (estado == 200 ? "{\"id\":\"re_id_" + claves.size() + "\"}"
                    : "{\"message\":\"" + PARA + " rechazado\"}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(estado, r.length);
            ex.getResponseBody().write(r);
            ex.close();
        });
        servidor.start();
        var base = URI.create("http://127.0.0.1:" + servidor.getAddress().getPort());
        var correo = TransportesDeCorreo.resend(HttpClient.newHttpClient(), base, CLAVE,
                new TransportesDeCorreo.Remitente("no-reply@koralabs.fit", "Kora", "support@koralabs.fit"),
                Duration.ofSeconds(1));
        envio = new EnvioDeCorreo(correo);
        envio.pausaEntreIntentosMs = 50;
    }

    @AfterEach
    void parar() throws Exception {
        envio.cerrar();
        servidor.stop(0);
    }

    void enviarYEsperar(CorreoSaliente.Mensaje m) throws Exception {
        envio.trasConfirmar(m);
        assertTrue(envio.esperarVacio(15_000));
    }

    CorreoSaliente.Mensaje mensaje() {
        return new CorreoSaliente.Mensaje("RECUPERACION_CONTRASENA", PARA, "Recuperación de contraseña — Kora",
                "Tu código de recuperación es:\n\n" + CODIGO, "<td>" + CODIGO + "</td>");
    }

    void logSeguro(CapturedOutput salida) {
        String log = salida.getAll();
        assertFalse(log.contains(CLAVE), "la clave nunca sale en el log");
        assertFalse(log.contains(CODIGO), "el codigo nunca sale en el log");
        assertFalse(log.contains(PARA), "el destinatario nunca sale en el log");
    }

    @Test
    @DisplayName("exito: un intento, CORREO_ENVIADO con el id de Resend y aviso de que aceptado no es entregado")
    void exito(CapturedOutput salida) throws Exception {
        enviarYEsperar(mensaje());
        assertEquals(1, claves.size());
        assertTrue(salida.getAll().contains("CORREO_ENVIADO tipo=RECUPERACION_CONTRASENA transporte=resend intento=1"
                + " id_proveedor=re_id_1 (aceptado por el proveedor; la llegada al buzon no se confirma aqui)"));
        logSeguro(salida);
    }

    @Test
    @DisplayName("HTTP 429 y despues 200: dos intentos con la MISMA Idempotency-Key (Resend no lo duplica)")
    void limiteYReintento(CapturedOutput salida) throws Exception {
        guion.add(429);
        enviarYEsperar(mensaje());
        assertEquals(2, claves.size());
        assertNotNull(claves.get(0));
        assertEquals(claves.get(0), claves.get(1));
        assertTrue(salida.getAll().contains("causa=resend: HTTP 429 reintentable=true"));
        assertTrue(salida.getAll().contains("intento=2 id_proveedor=re_id_2"));
        logSeguro(salida);
    }

    @Test
    @DisplayName("timeout y despues 200: el reintento repite la clave; si el primero llego, Resend no envia otro")
    void timeoutYReintento(CapturedOutput salida) throws Exception {
        guion.add("tarda");
        enviarYEsperar(mensaje());
        assertEquals(2, claves.size());
        assertEquals(claves.get(0), claves.get(1));
        assertTrue(salida.getAll().contains("causa=resend: HttpTimeoutException reintentable=true"));
        logSeguro(salida);
    }

    @Test
    @DisplayName("HTTP 500 dos veces: se detiene en dos intentos y deja CORREO_NO_ENVIADO (sin reintentos ilimitados)")
    void errorDelProveedor(CapturedOutput salida) throws Exception {
        guion.add(500);
        guion.add(500);
        guion.add(500);
        enviarYEsperar(mensaje());
        assertEquals(EnvioDeCorreo.INTENTOS, claves.size());
        assertTrue(salida.getAll().contains("CORREO_NO_ENVIADO tipo=RECUPERACION_CONTRASENA transporte=resend"
                + " intentos=2"));
        logSeguro(salida);
    }

    @Test
    @DisplayName("corte de conexion dos veces: dos intentos y CORREO_NO_ENVIADO")
    void corte(CapturedOutput salida) throws Exception {
        guion.add("corta");
        guion.add("corta");
        enviarYEsperar(mensaje());
        assertEquals(2, claves.size());
        assertTrue(salida.getAll().contains("CORREO_NO_ENVIADO"));
        logSeguro(salida);
    }

    @Test
    @DisplayName("clave incorrecta (401) o dominio no autorizado (403): UN intento y CORREO_NO_ENVIADO")
    void definitivos(CapturedOutput salida) throws Exception {
        for (int estado : new int[]{401, 403, 422}) {
            claves.clear();
            guion.add(estado);
            enviarYEsperar(mensaje());
            assertEquals(1, claves.size(), "HTTP " + estado + " no se reintenta");
            assertTrue(salida.getAll().contains("causa=resend: HTTP " + estado + " reintentable=false"));
        }
        assertTrue(salida.getAll().contains("CORREO_NO_ENVIADO tipo=RECUPERACION_CONTRASENA transporte=resend"
                + " intentos=1"));
        logSeguro(salida);
    }

    @Test
    @DisplayName("Resend no disponible (nada escucha): dos intentos, CORREO_NO_ENVIADO y log seguro")
    void noDisponible(CapturedOutput salida) throws Exception {
        servidor.stop(0);
        enviarYEsperar(mensaje());
        assertTrue(salida.getAll().contains("CORREO_NO_ENVIADO tipo=RECUPERACION_CONTRASENA transporte=resend"
                + " intentos=2"));
        logSeguro(salida);
    }

    @Test
    @DisplayName("dos codigos distintos: dos mensajes con claves de idempotencia distintas")
    void dosCodigos() throws Exception {
        enviarYEsperar(mensaje());
        enviarYEsperar(mensaje());
        assertEquals(2, claves.size());
        assertNotEquals(claves.get(0), claves.get(1));
    }
}
