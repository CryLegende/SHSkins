package org.Cry_Legende.sHSkins.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WebTest {

    /** Répond à chaque connexion avec ce texte, puis se tait sans fermer. */
    private static ServerSocket service(String reponse) throws IOException {
        ServerSocket service = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        Thread fil = new Thread(() -> {
            try {
                while (true) {
                    Socket client = service.accept();
                    client.getInputStream().read(new byte[4096]);
                    client.getOutputStream().write(reponse.getBytes(StandardCharsets.UTF_8));
                    client.getOutputStream().flush();
                }
            } catch (IOException e) {
                // fin de l'essai
            }
        });
        fil.setDaemon(true);
        fil.start();
        return service;
    }

    private static HttpRequest requete(ServerSocket service) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + service.getLocalPort() + "/")).GET().build();
    }

    @Test
    @Timeout(20)
    void uneReponseQuiSArreteAuMilieuEstAbandonnee() throws Exception {
        try (ServerSocket service = service("HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\nmoitié"); HttpClient http = HttpClient.newHttpClient()) {
            assertThrows(HttpTimeoutException.class, () -> Web.send(http, requete(service), HttpResponse.BodyHandlers.ofString(), 1));
            CompletionException e = assertThrows(CompletionException.class,
                () -> Web.async(http, requete(service), HttpResponse.BodyHandlers.ofString(), 1).join());
            assertInstanceOf(HttpTimeoutException.class, e.getCause());
        }
    }

    @Test
    @Timeout(20)
    void uneReponseEntiereEstRendue() throws Exception {
        try (ServerSocket service = service("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nok"); HttpClient http = HttpClient.newHttpClient()) {
            assertEquals("ok", Web.send(http, requete(service), HttpResponse.BodyHandlers.ofString(), 10).body());
        }
    }

    @Test
    @Timeout(20)
    void unServiceArreteEstUneErreurOrdinaire() throws Exception {
        ServerSocket ferme = service("");
        ferme.close();
        try (HttpClient http = HttpClient.newHttpClient()) {
            assertThrows(IOException.class, () -> Web.send(http, requete(ferme), HttpResponse.BodyHandlers.ofString(), 10));
        }
    }
}
