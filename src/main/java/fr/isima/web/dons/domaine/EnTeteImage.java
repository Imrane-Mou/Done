package fr.isima.web.dons.domaine;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;
import java.util.zip.CRC32;

/**
 * Lecture de l'en-tête d'une image JPEG, PNG ou WebP : ses dimensions, si l'en-tête est
 * bien formé. La signature ({@link FormatPhoto#reconnaitre}) ne regarde que les premiers
 * octets ; l'en-tête vérifie que la suite est bien celle d'une image (un fichier
 * quelconque précédé de la signature est refusé) et donne le nombre de pixels annoncé,
 * que l'application borne ({@link Photo#PIXELS_MAX}) pour qu'une petite image ne puisse
 * pas réclamer des gigaoctets de mémoire au navigateur qui l'affiche.
 * <p>
 * Seul l'en-tête est lu : l'image n'est jamais décodée sur le serveur.
 */
public final class EnTeteImage {

    /** Largeur et hauteur en pixels, strictement positives. */
    public record Dimensions(int largeur, int hauteur) {

        public long pixels() {
            return (long) largeur * hauteur;
        }
    }

    private EnTeteImage() {
    }

    /** Dimensions de l'image d'après son en-tête ; vide si l'en-tête est absent, tronqué ou incohérent. */
    public static Optional<Dimensions> dimensions(FormatPhoto format, byte[] octets) {
        if (format == null || octets == null) {
            return Optional.empty();
        }
        return switch (format) {
            case JPEG -> jpeg(octets);
            case PNG -> png(octets);
            case WEBP -> webp(octets);
        };
    }

    // ------------------------------------------------------------------- JPEG

    /**
     * Parcourt les segments qui suivent SOI jusqu'à l'en-tête de trame (SOF), qui porte
     * hauteur et largeur. Un segment qui déborde du fichier, ou le début des données
     * compressées (SOS) avant toute trame, rend l'image invalide.
     */
    private static Optional<Dimensions> jpeg(byte[] o) {
        int i = 2;
        while (i + 4 <= o.length) {
            if ((o[i] & 0xFF) != 0xFF) {
                return Optional.empty();
            }
            int marqueur = o[i + 1] & 0xFF;
            if (marqueur == 0xFF) {
                i++;
                continue;
            }
            if (marqueur == 0x01 || (marqueur >= 0xD0 && marqueur <= 0xD8)) {
                i += 2;
                continue;
            }
            if (marqueur == 0xD9 || marqueur == 0xDA) {
                return Optional.empty();
            }
            int longueur = u16be(o, i + 2);
            if (longueur < 2 || i + 2 + longueur > o.length) {
                return Optional.empty();
            }
            if (estDebutDeTrame(marqueur)) {
                return longueur < 8 ? Optional.empty() : positives(u16be(o, i + 7), u16be(o, i + 5));
            }
            i += 2 + longueur;
        }
        return Optional.empty();
    }

    /** SOF0 à SOF15, hormis DHT (C4), JPG (C8) et DAC (CC), qui partagent la plage. */
    private static boolean estDebutDeTrame(int marqueur) {
        return marqueur >= 0xC0 && marqueur <= 0xCF && marqueur != 0xC4 && marqueur != 0xC8 && marqueur != 0xCC;
    }

    // -------------------------------------------------------------------- PNG

    /** Premier bloc : IHDR, de 13 octets, dont le CRC doit être exact. */
    private static Optional<Dimensions> png(byte[] o) {
        if (o.length < 33 || u32be(o, 8) != 13 || !ascii(o, 12, "IHDR")) {
            return Optional.empty();
        }
        CRC32 crc = new CRC32();
        crc.update(o, 12, 17);
        if (crc.getValue() != u32be(o, 29)) {
            return Optional.empty();
        }
        long largeur = u32be(o, 16);
        long hauteur = u32be(o, 20);
        return largeur > Integer.MAX_VALUE || hauteur > Integer.MAX_VALUE ? Optional.empty()
                : positives((int) largeur, (int) hauteur);
    }

    // ------------------------------------------------------------------- WebP

    /**
     * Conteneur RIFF non tronqué, puis premier bloc : VP8 (avec perte), VP8L (sans perte)
     * ou VP8X (étendu, dimensions du canevas).
     */
    private static Optional<Dimensions> webp(byte[] o) {
        if (o.length < 30) {
            return Optional.empty();
        }
        long tailleRiff = u32le(o, 4);
        long tailleBloc = u32le(o, 16);
        if (8 + tailleRiff > o.length || 20 + tailleBloc > 8 + tailleRiff) {
            return Optional.empty();
        }
        if (ascii(o, 12, "VP8 ")) {
            // Image clé (bit 0 du marqueur de trame à 0), code de départ 9D 01 2A, puis 14 bits par dimension.
            boolean imageCle = (o[20] & 0x01) == 0;
            boolean codeDeDepart = (o[23] & 0xFF) == 0x9D && (o[24] & 0xFF) == 0x01 && (o[25] & 0xFF) == 0x2A;
            return tailleBloc >= 10 && imageCle && codeDeDepart
                    ? positives(u16le(o, 26) & 0x3FFF, u16le(o, 28) & 0x3FFF) : Optional.empty();
        }
        if (ascii(o, 12, "VP8L")) {
            // Signature 0x2F, puis largeur - 1 et hauteur - 1 sur 14 bits, et une version nulle.
            long bits = u32le(o, 21);
            return tailleBloc >= 5 && (o[20] & 0xFF) == 0x2F && (bits >>> 29) == 0
                    ? positives((int) (bits & 0x3FFF) + 1, (int) ((bits >>> 14) & 0x3FFF) + 1) : Optional.empty();
        }
        if (ascii(o, 12, "VP8X")) {
            // Canevas : largeur - 1 et hauteur - 1 sur 24 bits.
            return tailleBloc < 10 ? Optional.empty() : positives(u24le(o, 24) + 1, u24le(o, 27) + 1);
        }
        return Optional.empty();
    }

    // ----------------------------------------------------------------- octets

    private static Optional<Dimensions> positives(int largeur, int hauteur) {
        return largeur > 0 && hauteur > 0 ? Optional.of(new Dimensions(largeur, hauteur)) : Optional.empty();
    }

    private static boolean ascii(byte[] o, int position, String texte) {
        byte[] attendu = texte.getBytes(StandardCharsets.US_ASCII);
        return o.length >= position + attendu.length
                && Arrays.equals(o, position, position + attendu.length, attendu, 0, attendu.length);
    }

    private static int u16be(byte[] o, int i) {
        return ((o[i] & 0xFF) << 8) | (o[i + 1] & 0xFF);
    }

    private static long u32be(byte[] o, int i) {
        return ((long) (o[i] & 0xFF) << 24) | ((o[i + 1] & 0xFF) << 16) | ((o[i + 2] & 0xFF) << 8) | (o[i + 3] & 0xFF);
    }

    private static int u16le(byte[] o, int i) {
        return (o[i] & 0xFF) | ((o[i + 1] & 0xFF) << 8);
    }

    private static int u24le(byte[] o, int i) {
        return (o[i] & 0xFF) | ((o[i + 1] & 0xFF) << 8) | ((o[i + 2] & 0xFF) << 16);
    }

    private static long u32le(byte[] o, int i) {
        return (o[i] & 0xFF) | ((o[i + 1] & 0xFF) << 8) | ((o[i + 2] & 0xFF) << 16) | ((long) (o[i + 3] & 0xFF) << 24);
    }
}
