package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.domaine.EnTeteImage;
import fr.isima.web.dons.domaine.EnTeteImage.Dimensions;
import fr.isima.web.dons.domaine.FormatPhoto;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * En-tête des images : dimensions lues sur de vraies images, refus des fichiers qui
 * n'ont d'une image que la signature, ou dont l'en-tête est tronqué ou incohérent.
 */
class EnTeteImageTest {

    /** Plus petit WebP sans perte valide : 1 × 1 pixel (34 octets). */
    private static final byte[] WEBP_SANS_PERTE = octets(
            0x52, 0x49, 0x46, 0x46, 0x1A, 0x00, 0x00, 0x00, 0x57, 0x45, 0x42, 0x50,
            0x56, 0x50, 0x38, 0x4C, 0x0D, 0x00, 0x00, 0x00,
            0x2F, 0x00, 0x00, 0x00, 0x10, 0x07, 0x10, 0x11, 0x11, 0x88, 0x88, 0xFE, 0x07, 0x00);

    private static byte[] octets(int... valeurs) {
        byte[] resultat = new byte[valeurs.length];
        for (int i = 0; i < valeurs.length; i++) {
            resultat[i] = (byte) valeurs[i];
        }
        return resultat;
    }

    private static byte[] image(String format, int largeur, int hauteur) throws IOException {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(largeur, hauteur, BufferedImage.TYPE_INT_RGB), format, sortie);
        return sortie.toByteArray();
    }

    /** Signature PNG et bloc IHDR (CRC exact) annonçant les dimensions données, sans données d'image. */
    static byte[] enTetePng(int largeur, int hauteur) {
        ByteBuffer tampon = ByteBuffer.allocate(33);
        tampon.put(octets(0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n')).putInt(13)
                .put("IHDR".getBytes(StandardCharsets.US_ASCII))
                .putInt(largeur).putInt(hauteur).put(octets(8, 2, 0, 0, 0));
        CRC32 crc = new CRC32();
        crc.update(tampon.array(), 12, 17);
        return tampon.putInt((int) crc.getValue()).array();
    }

    /** Conteneur RIFF/WebP d'un seul bloc de 10 octets. */
    private static byte[] webp(String bloc, byte[] contenu) {
        ByteBuffer tampon = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN);
        tampon.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(22)
                .put("WEBP".getBytes(StandardCharsets.US_ASCII))
                .put(bloc.getBytes(StandardCharsets.US_ASCII)).putInt(10).put(contenu);
        return tampon.array();
    }

    // ---------------------------------------------------------------- lecture

    @Test
    void vraiesImages_dimensionsDeLEnTete() throws IOException {
        assertThat(EnTeteImage.dimensions(FormatPhoto.PNG, image("png", 3, 2))).contains(new Dimensions(3, 2));
        assertThat(EnTeteImage.dimensions(FormatPhoto.JPEG, image("jpg", 4, 5))).contains(new Dimensions(4, 5));
        assertThat(EnTeteImage.dimensions(FormatPhoto.WEBP, WEBP_SANS_PERTE)).contains(new Dimensions(1, 1));
    }

    @Test
    void webp_avecPerte_etEtendu() {
        // VP8 : image clé, code de départ 9D 01 2A, 320 × 240.
        byte[] avecPerte = webp("VP8 ", octets(0x10, 0x02, 0x00, 0x9D, 0x01, 0x2A, 0x40, 0x01, 0xF0, 0x00));
        // VP8X : canevas de 640 × 480 (largeur - 1 et hauteur - 1 sur 24 bits).
        byte[] etendu = webp("VP8X", octets(0x00, 0x00, 0x00, 0x00, 0x7F, 0x02, 0x00, 0xDF, 0x01, 0x00));

        assertThat(EnTeteImage.dimensions(FormatPhoto.WEBP, avecPerte)).contains(new Dimensions(320, 240));
        assertThat(EnTeteImage.dimensions(FormatPhoto.WEBP, etendu)).contains(new Dimensions(640, 480));
    }

    @Test
    void nombreDePixels_sansDepassementDEntier() {
        assertThat(new Dimensions(100_000, 100_000).pixels()).isEqualTo(10_000_000_000L);
        assertThat(EnTeteImage.dimensions(FormatPhoto.PNG, enTetePng(60_000, 50_000)))
                .hasValueSatisfying(d -> assertThat(d.pixels()).isEqualTo(3_000_000_000L));
    }

    // ------------------------------------------------------------------ refus

    @Test
    void jpeg_signatureSuivieDAutreChose_tronque_ouSansTrame_refuse() throws IOException {
        byte[] html = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.US_ASCII);
        byte[] deguise = ByteBuffer.allocate(4 + html.length).put(octets(0xFF, 0xD8, 0xFF, 0xE0)).put(html).array();
        byte[] vraie = image("jpg", 4, 5);

        assertThat(EnTeteImage.dimensions(FormatPhoto.JPEG, deguise)).isEmpty();
        assertThat(EnTeteImage.dimensions(FormatPhoto.JPEG, Arrays.copyOf(vraie, 20))).as("tronquée").isEmpty();
        assertThat(EnTeteImage.dimensions(FormatPhoto.JPEG, octets(0xFF, 0xD8, 0xFF, 0xDA, 0x00, 0x08, 0, 0, 0, 0)))
                .as("données compressées avant toute trame").isEmpty();
        assertThat(EnTeteImage.dimensions(FormatPhoto.JPEG, octets(0xFF, 0xD8, 0xFF, 0xD9))).as("fin d'image").isEmpty();
    }

    @Test
    void png_crcFaux_dimensionNulle_ouAutreBloc_refuse() throws IOException {
        byte[] vraie = image("png", 3, 2);
        byte[] crcFaux = vraie.clone();
        crcFaux[19] = 9;
        byte[] signatureSeule = Arrays.copyOf(octets(0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'), 40);

        assertThat(EnTeteImage.dimensions(FormatPhoto.PNG, crcFaux)).as("largeur altérée").isEmpty();
        assertThat(EnTeteImage.dimensions(FormatPhoto.PNG, enTetePng(0, 2))).isEmpty();
        assertThat(EnTeteImage.dimensions(FormatPhoto.PNG, signatureSeule)).isEmpty();
        assertThat(EnTeteImage.dimensions(FormatPhoto.PNG, Arrays.copyOf(vraie, 30))).as("tronquée").isEmpty();
    }

    @Test
    void webp_tronque_blocInconnu_ouVersionInconnue_refuse() {
        byte[] tronque = Arrays.copyOf(WEBP_SANS_PERTE, 32);
        byte[] blocInconnu = WEBP_SANS_PERTE.clone();
        blocInconnu[15] = 'Z';
        byte[] version = WEBP_SANS_PERTE.clone();
        version[24] = (byte) 0x30;
        byte[] avecPerteSansCode = webp("VP8 ", octets(0x10, 0x02, 0x00, 0x00, 0x00, 0x00, 0x40, 0x01, 0xF0, 0x00));

        assertThat(EnTeteImage.dimensions(FormatPhoto.WEBP, tronque)).as("taille RIFF > fichier").isEmpty();
        assertThat(EnTeteImage.dimensions(FormatPhoto.WEBP, blocInconnu)).isEmpty();
        assertThat(EnTeteImage.dimensions(FormatPhoto.WEBP, version)).isEmpty();
        assertThat(EnTeteImage.dimensions(FormatPhoto.WEBP, avecPerteSansCode)).isEmpty();
    }

    @Test
    void absenceDOctets_refuse() {
        for (FormatPhoto format : FormatPhoto.values()) {
            assertThat(EnTeteImage.dimensions(format, null)).isEmpty();
            assertThat(EnTeteImage.dimensions(format, new byte[0])).isEmpty();
        }
        assertThat(EnTeteImage.dimensions(null, WEBP_SANS_PERTE)).isEmpty();
    }
}
