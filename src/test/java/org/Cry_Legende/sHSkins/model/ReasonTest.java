package org.Cry_Legende.sHSkins.model;

import org.Cry_Legende.sHSkins.service.Web;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReasonTest {

    /** Java rend ici une erreur sans aucun message : la console lisait « null ». */
    @Test
    void unServiceQuiRefuseLaConnexionLeDit() throws Exception {
        int ferme;
        try (ServerSocket libre = new ServerSocket(0)) {
            ferme = libre.getLocalPort();
        }
        HttpRequest demande = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + ferme + "/")).build();
        try (HttpClient http = HttpClient.newHttpClient()) {
            IOException erreur = assertThrows(IOException.class, () -> Web.send(http, demande, HttpResponse.BodyHandlers.ofString(), 5));
            assertEquals("service injoignable", Reason.of(erreur));
        }
    }

    @Test
    void leMessageDeLErreurSinonSonNom() {
        assertEquals("le site ne répond pas", Reason.of(new CompletionException(new IllegalStateException("le site ne répond pas"))));
        assertEquals("IllegalStateException", Reason.of(new IllegalStateException()));
        assertEquals("IllegalStateException", Reason.of(new CompletionException(new IllegalStateException(" "))));
    }
}
