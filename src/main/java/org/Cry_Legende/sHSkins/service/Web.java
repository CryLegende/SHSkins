package org.Cry_Legende.sHSkins.service;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Requêtes HTTP avec un vrai délai. Celui d'une requête Java s'arrête aux en-têtes : un service qui se tait au milieu de sa réponse
 * laisserait un joueur à la porte du réseau, ou un fil bloqué jusqu'au redémarrage.
 */
public final class Web {

    private Web() {
    }

    /**
     * La réponse entière dans ce délai, connexion comprise, sinon {@link HttpTimeoutException}. La suite tourne dans le pool commun,
     * jamais sur le fil qui compte les délais de toute la machine Java : elle peut lire la base.
     */
    public static <T> CompletableFuture<HttpResponse<T>> async(HttpClient http, HttpRequest request, HttpResponse.BodyHandler<T> body, int seconds) {
        CompletableFuture<HttpResponse<T>> call = http.sendAsync(request, body);
        return call.copy().orTimeout(seconds, TimeUnit.SECONDS).handleAsync((response, error) -> {
            if (error == null) {
                return response;
            }
            call.cancel(true);
            Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
            throw new CompletionException(cause instanceof TimeoutException
                ? new HttpTimeoutException("pas de réponse complète en " + seconds + " s") : cause);
        });
    }

    /** La même chose, en attendant la réponse. */
    public static <T> HttpResponse<T> send(HttpClient http, HttpRequest request, HttpResponse.BodyHandler<T> body, int seconds)
            throws IOException, InterruptedException {
        try {
            return async(http, request, body, seconds).get();
        } catch (ExecutionException e) {
            throw e.getCause() instanceof IOException cause ? cause : new IOException(e.getCause());
        }
    }
}
