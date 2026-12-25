package org.Cry_Legende.sHSkins.model;

import java.net.ConnectException;
import java.nio.channels.UnresolvedAddressException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

/** Ce qui n'a pas marché, en une ligne pour la console ou le staff. */
public final class Reason {

    private Reason() {
    }

    /**
     * Le message de l'erreur, sinon le genre de panne : Java n'en donne aucun quand un service refuse la connexion ou que son adresse
     * est introuvable.
     */
    public static String of(Throwable error) {
        boolean wrapped = error instanceof CompletionException || error instanceof ExecutionException;
        Throwable cause = wrapped && error.getCause() != null ? error.getCause() : error;
        if (cause.getMessage() != null && !cause.getMessage().isBlank()) {
            return cause.getMessage();
        }
        return cause instanceof ConnectException || cause instanceof UnresolvedAddressException ? "service injoignable" : cause.getClass().getSimpleName();
    }
}
