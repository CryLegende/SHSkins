package org.Cry_Legende.sHSkins.service;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MineSkinQueueTest {

    private static final String HASH = "31f477eb1a7beee631c2ca64d06f8f68fa93a3386d04452ab27f43acdf1b60cb";

    private static String hash(String texture) {
        return MineSkinQueue.hash(JsonParser.parseString("{\"skin\":{\"texture\":" + texture + "}}").getAsJsonObject());
    }

    @Test
    void lEmpreinteVientDuChampOuDeLAdresse() {
        assertEquals(HASH, hash("{\"hash\":{\"skin\":\"" + HASH + "\"}}"));
        assertEquals(HASH, hash("{\"url\":{\"skin\":\"https://textures.minecraft.net/texture/" + HASH + "\"}}"));
    }

    @Test
    void uneReponseSansVraieEmpreinteNEnDonnePas() {
        assertNull(hash("{}"));
        assertNull(hash("{\"hash\":{\"skin\":\"\"}}"));
        assertNull(hash("{\"hash\":{\"skin\":\"en attente\"}}"));
        assertNull(hash("{\"url\":{\"skin\":\"https://exemple.fr/erreur.html\"}}"));
        assertNull(MineSkinQueue.hash(null));
    }
}
