package org.Cry_Legende.sHSkins.model;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Empreintes d'un skin refusé par le staff : celle des pixels de l'image du site, celle de la texture appliquée. */
public final class SkinImage {

    private SkinImage() {
    }

    /**
     * Empreinte des pixels : la même image renvoyée sur le site, même réenregistrée, garde la même. Une image illisible
     * donne l'empreinte de ses octets.
     */
    public static String hash(byte[] png) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            BufferedImage image = null;
            try {
                image = ImageIO.read(new ByteArrayInputStream(png));
            } catch (IOException | RuntimeException ignored) {
                // image abîmée : ses octets servent
            }
            if (image == null) {
                digest.update(png);
            } else {
                int width = image.getWidth();
                int height = image.getHeight();
                ByteBuffer pixels = ByteBuffer.allocate(8 + 4 * width * height);
                pixels.putInt(width).putInt(height);
                for (int argb : image.getRGB(0, 0, width, height, null, 0, width)) {
                    // la couleur d'un pixel invisible ne compte pas
                    pixels.putInt((argb >>> 24) == 0 ? 0 : argb);
                }
                digest.update(pixels.array());
            }
            return "img:" + HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
