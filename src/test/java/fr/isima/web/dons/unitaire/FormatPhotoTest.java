package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.domaine.FormatPhoto;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** Le format d'une photo est déduit de ses octets, jamais du type déclaré. */
class FormatPhotoTest {

    @Test
    void signaturesReconnues() {
        assertThat(FormatPhoto.reconnaitre(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xDB}))
                .contains(FormatPhoto.JPEG);
        assertThat(FormatPhoto.reconnaitre(new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0}))
                .contains(FormatPhoto.PNG);
        assertThat(FormatPhoto.reconnaitre(new byte[]{'R', 'I', 'F', 'F', 1, 2, 3, 4, 'W', 'E', 'B', 'P', 'V'}))
                .contains(FormatPhoto.WEBP);
    }

    @Test
    void autresContenus_refuses() {
        assertThat(FormatPhoto.reconnaitre(null)).isEmpty();
        assertThat(FormatPhoto.reconnaitre(new byte[0])).isEmpty();
        // Signature tronquée, conteneur RIFF qui n'est pas du WebP (WAV), SVG, GIF.
        assertThat(FormatPhoto.reconnaitre(new byte[]{(byte) 0xFF, (byte) 0xD8})).isEmpty();
        assertThat(FormatPhoto.reconnaitre(new byte[]{'R', 'I', 'F', 'F', 1, 2, 3, 4, 'W', 'A', 'V', 'E'})).isEmpty();
        assertThat(FormatPhoto.reconnaitre("<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8)))
                .isEmpty();
        assertThat(FormatPhoto.reconnaitre("GIF89a".getBytes(StandardCharsets.US_ASCII))).isEmpty();
    }

    @Test
    void typeMediaEtExtension() {
        assertThat(FormatPhoto.JPEG.getTypeMedia()).isEqualTo("image/jpeg");
        assertThat(FormatPhoto.WEBP.getExtension()).isEqualTo("webp");
    }
}
