package fr.isima.web.dons.domaine;

import java.util.Arrays;
import java.util.Optional;

/**
 * Formats d'image acceptés pour les photos d'annonce. Le format est reconnu à la
 * <b>signature</b> du fichier (ses premiers octets), jamais au type déclaré par le
 * client : un fichier quelconque renommé en {@code .jpg} est refusé.
 */
public enum FormatPhoto {

    JPEG("image/jpeg", "jpg"),
    PNG("image/png", "png"),
    WEBP("image/webp", "webp");

    private static final byte[] SIGNATURE_JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] SIGNATURE_PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    /** WebP : conteneur RIFF ({@code RIFF....WEBP}). */
    private static final byte[] SIGNATURE_RIFF = {'R', 'I', 'F', 'F'};
    private static final byte[] SIGNATURE_WEBP = {'W', 'E', 'B', 'P'};

    private final String typeMedia;
    private final String extension;

    FormatPhoto(String typeMedia, String extension) {
        this.typeMedia = typeMedia;
        this.extension = extension;
    }

    /** Format dont les octets portent la signature, vide s'il ne s'agit pas d'une image acceptée. */
    public static Optional<FormatPhoto> reconnaitre(byte[] octets) {
        if (octets == null) {
            return Optional.empty();
        }
        if (commencePar(octets, 0, SIGNATURE_JPEG)) {
            return Optional.of(JPEG);
        }
        if (commencePar(octets, 0, SIGNATURE_PNG)) {
            return Optional.of(PNG);
        }
        if (commencePar(octets, 0, SIGNATURE_RIFF) && commencePar(octets, 8, SIGNATURE_WEBP)) {
            return Optional.of(WEBP);
        }
        return Optional.empty();
    }

    private static boolean commencePar(byte[] octets, int position, byte[] signature) {
        return octets.length >= position + signature.length
                && Arrays.equals(octets, position, position + signature.length, signature, 0, signature.length);
    }

    /** Type de média servi ({@code Content-Type}). */
    public String getTypeMedia() {
        return typeMedia;
    }

    public String getExtension() {
        return extension;
    }
}
