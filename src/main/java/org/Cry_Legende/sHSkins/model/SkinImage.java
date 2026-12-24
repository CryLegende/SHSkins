package org.Cry_Legende.sHSkins.model;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

/** Empreintes d'un skin refusé par le staff : celle des pixels de l'image du site, celle de la texture appliquée. */
public final class SkinImage {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    /** Côté maximal d'une image lue, en pixels : un skin en fait 64, et une image géante remplirait la mémoire du proxy. */
    private static final int MAX_SIDE = 1024;

    private SkinImage() {
    }

    /** Une image PNG, d'une taille de skin. Lu dans son en-tête, sans la décoder. */
    public static boolean isSkin(byte[] data) {
        if (data == null || data.length < 24 || !Arrays.equals(data, 0, PNG.length, PNG, 0, PNG.length)) {
            return false;
        }
        ByteBuffer header = ByteBuffer.wrap(data);
        int width = header.getInt(16);
        int height = header.getInt(20);
        return width > 0 && width <= MAX_SIDE && height > 0 && height <= MAX_SIDE;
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
