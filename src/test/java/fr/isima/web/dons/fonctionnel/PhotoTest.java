package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Photo;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Photos des annonces : sous-ressource {@code /annonces/{id}/photos}, mêmes règles
 * d'accès que l'annonce, image immuable servie avec un cache long, ETag de
 * l'annonce modifié à chaque ajout ou retrait.
 */
class PhotoTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";
    private static final String HAL_FORMS = "application/prs.hal-forms+json";

    private Utilisateur marie;
    private Annonce velo;
    private byte[] png;

    @BeforeEach
    void preparer() throws IOException {
        marie = fabrique.utilisateur("marie");
        fabrique.utilisateur("paul");
        velo = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
        png = imagePng();
    }

    /** Vraie image PNG (1 × 1 pixel), pour un aller-retour octet pour octet. */
    private static byte[] imagePng() throws IOException {
        return imagePng(0);
    }

    /** Image PNG d'un pixel de la couleur donnée : deux couleurs, deux contenus distincts. */
    private static byte[] imagePng(int couleur) throws IOException {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, couleur);
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        ImageIO.write(image, "png", sortie);
        return sortie.toByteArray();
    }

    private String photos(Annonce annonce) {
        return "/annonces/" + annonce.getId() + "/photos";
    }

    /** Ajout par l'API ; renvoie l'URL de l'image ({@code Location}). */
    private String ajouter(Annonce annonce, String pseudo) throws Exception {
        return ajouter(annonce, pseudo, png);
    }

    private String ajouter(Annonce annonce, String pseudo, byte[] image) throws Exception {
        return mvc.perform(post(photos(annonce)).contentType(MediaType.IMAGE_PNG).content(image)
                        .header(HttpHeaders.AUTHORIZATION, bearer(pseudo)).accept(HAL))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
    }

    private static String chemin(String url) {
        return url.replace("http://localhost", "");
    }

    // ------------------------------------------------------------------ API

    @Test
    void ajouter_puisLire_imageIdentiqueAvecCacheLongEt304() throws Exception {
        MvcResult creation = mvc.perform(post(photos(velo)).contentType(MediaType.IMAGE_PNG).content(png)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).accept(HAL))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, containsString(photos(velo) + "/")))
                .andExpect(jsonPath("$.typeMedia").value("image/png"))
                .andExpect(jsonPath("$.taille").value(png.length))
                .andExpect(jsonPath("$._links.self.type").value("image/png"))
                .andReturn();
        String image = chemin(creation.getResponse().getHeader(HttpHeaders.LOCATION));
        String etag = creation.getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(etag).matches("\"photo-\\d+-0-png\"");

        mvc.perform(get(image))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(png))
                .andExpect(header().string(HttpHeaders.ETAG, etag))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL,
                        allOf(containsString("public"), containsString("max-age=86400"), containsString("immutable"))))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("inline")));
        mvc.perform(get(image).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("immutable")));
    }

    @Test
    void ajouter_modifieLETagDeLAnnonce_etAjouteSesLiensPhoto() throws Exception {
        String avant = etag("/annonces/" + velo.getId(), "marie");

        String image = ajouter(velo, "marie");

        assertThat(etag("/annonces/" + velo.getId(), "marie")).isNotEqualTo(avant);
        mvc.perform(get("/annonces/" + velo.getId()).accept(HAL))
                // Toujours un tableau, même avec une seule photo.
                .andExpect(jsonPath("$._links.photo", hasSize(1)))
                .andExpect(jsonPath("$._links.photo[0].href").value(image))
                .andExpect(jsonPath("$._links.photo[0].type").value("image/png"))
                .andExpect(jsonPath("$._links.photos.href", endsWith(photos(velo))))
                // Les identifiants ne servent qu'aux vues HTML : un client suit les liens.
                .andExpect(jsonPath("$.photos").doesNotExist());
    }

    @Test
    void retirer_idempotent_puisImageIntrouvable() throws Exception {
        String image = chemin(ajouter(velo, "marie"));
        String avant = etag("/annonces/" + velo.getId(), "marie");

        mvc.perform(delete(image).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNoContent());
        mvc.perform(delete(image).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNoContent());

        mvc.perform(get(image)).andExpect(status().isNotFound());
        assertThat(etag("/annonces/" + velo.getId(), "marie")).isNotEqualTo(avant);
        mvc.perform(get("/annonces/" + velo.getId()).accept(HAL))
                .andExpect(jsonPath("$._links.photo").doesNotExist());
    }

    @Test
    void ecritures_reserveesAuDonneur() throws Exception {
        String image = chemin(ajouter(velo, "marie"));

        mvc.perform(post(photos(velo)).contentType(MediaType.IMAGE_PNG).content(png)
                        .header(HttpHeaders.AUTHORIZATION, bearer("paul")).accept(HAL))
                .andExpect(status().isForbidden());
        mvc.perform(delete(image).header(HttpHeaders.AUTHORIZATION, bearer("paul")).accept(HAL))
                .andExpect(status().isForbidden());
        mvc.perform(post(photos(velo)).contentType(MediaType.IMAGE_PNG).content(png).accept(HAL))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void brouillon_photoInvisibleDAutrui_etPriveePourLeDonneur() throws Exception {
        Annonce brouillon = fabrique.annonce(marie).statut(StatutAnnonce.BROUILLON).enregistrer();
        String image = chemin(ajouter(brouillon, "marie"));

        mvc.perform(get(image)).andExpect(status().isNotFound());
        mvc.perform(get(image).header(HttpHeaders.AUTHORIZATION, bearer("paul"))).andExpect(status().isNotFound());
        mvc.perform(get(image).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL,
                        allOf(containsString("private"), not(containsString("public")))));
    }

    @Test
    void photoDemandeeSousUneAutreAnnonce_introuvable() throws Exception {
        Annonce table = fabrique.annonce(marie).titre("Table basse").enregistrer();
        String image = chemin(ajouter(velo, "marie"));

        mvc.perform(get(image.replace(photos(velo), photos(table)))).andExpect(status().isNotFound());
    }

    @Test
    void contenuQuiNEstPasUneImage_415() throws Exception {
        mvc.perform(post(photos(velo)).contentType(MediaType.IMAGE_JPEG)
                        .content("<svg onload=alert(1)/>".getBytes(StandardCharsets.UTF_8))
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).accept(HAL))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.type", endsWith("/photo-invalide")));
        mvc.perform(post(photos(velo)).contentType(MediaType.TEXT_PLAIN).content(png)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).accept(HAL))
                .andExpect(status().isUnsupportedMediaType());
    }

    /**
     * La signature ne suffit pas : l'en-tête doit être celui d'une image. Et une vraie image
     * de quelques kilo-octets qui annonce 30 millions de pixels (bombe de décompression pour
     * le navigateur des visiteurs) est refusée. Rien n'est enregistré.
     */
    @Test
    void signatureSansImage_415_tropDePixels_422() throws Exception {
        byte[] script = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.US_ASCII);
        byte[] deguise = new byte[4 + script.length];
        deguise[0] = (byte) 0xFF;
        deguise[1] = (byte) 0xD8;
        deguise[2] = (byte) 0xFF;
        deguise[3] = (byte) 0xE0;
        System.arraycopy(script, 0, deguise, 4, script.length);
        mvc.perform(post(photos(velo)).contentType(MediaType.IMAGE_JPEG).content(deguise)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).accept(HAL))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.type", endsWith("/photo-invalide")));

        ByteArrayOutputStream immense = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(6000, 5000, BufferedImage.TYPE_BYTE_BINARY), "png", immense);
        assertThat(immense.size()).as("quelques kilo-octets").isLessThan(Photo.TAILLE_MAX / 10);
        mvc.perform(post(photos(velo)).contentType(MediaType.IMAGE_PNG).content(immense.toByteArray())
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).accept(HAL))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type", endsWith("/regle-metier")))
                .andExpect(jsonPath("$.detail", containsString("6000 × 5000")))
                .andExpect(jsonPath("$.detail", containsString("25 millions")));

        mvc.perform(get(photos(velo)).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$._embedded.photos").isEmpty());
    }

    @Test
    void imageTropVolumineuse_413() throws Exception {
        byte[] grosse = Arrays.copyOf(png, Photo.TAILLE_MAX + 1);

        mvc.perform(post(photos(velo)).contentType(MediaType.IMAGE_PNG).content(grosse)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).accept(HAL))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.type", endsWith("/trop-volumineux")))
                .andExpect(jsonPath("$.detail", containsString("2 Mo")));
    }

    @Test
    void auDelaDuNombreMaximal_422() throws Exception {
        for (int i = 0; i < Annonce.MAX_PHOTOS; i++) {
            ajouter(velo, "marie", imagePng(i + 1));
        }
        mvc.perform(post(photos(velo)).contentType(MediaType.IMAGE_PNG).content(imagePng(0x00FF00))
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).accept(HAL))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type", endsWith("/regle-metier")));
    }

    /** Même contenu (même SHA-256) : refusé, l'annonce garde une seule photo. */
    @Test
    void memeImageDeuxFois_409() throws Exception {
        ajouter(velo, "marie");

        mvc.perform(post(photos(velo)).contentType(MediaType.IMAGE_PNG).content(png)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).accept(HAL))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type", endsWith("/doublon")))
                .andExpect(jsonPath("$.champ").value("photo"));
        mvc.perform(get(photos(velo)).accept(HAL))
                .andExpect(jsonPath("$._embedded.photos.length()").value(1));
    }

    @Test
    void ifMatch_facultatifMaisVerifie() throws Exception {
        String courant = etag("/annonces/" + velo.getId(), "marie");
        mvc.perform(post(photos(velo)).contentType(MediaType.IMAGE_PNG).content(png)
                        .header(HttpHeaders.IF_MATCH, courant)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).accept(HAL))
                .andExpect(status().isCreated());
        // L'ajout a incrémenté la version : l'ETag lu avant est périmé.
        mvc.perform(post(photos(velo)).contentType(MediaType.IMAGE_PNG).content(png)
                        .header(HttpHeaders.IF_MATCH, courant)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).accept(HAL))
                .andExpect(status().isPreconditionFailed());
    }

    @Test
    void image_negociee_406SiLeClientNAccepteQueDuJson() throws Exception {
        String image = chemin(ajouter(velo, "marie"));
        mvc.perform(get(image).accept(HAL)).andExpect(status().isNotAcceptable());
    }

    @Test
    void collection_metadonnees_etAffordancesDuSeulDonneur() throws Exception {
        mvc.perform(get(photos(velo)).accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.photos").isEmpty());
        String image = ajouter(velo, "marie");

        mvc.perform(get(photos(velo)).accept(HAL_FORMS).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.photos[0].typeMedia").value("image/png"))
                .andExpect(jsonPath("$._embedded.photos[0]._links.self.href").value(image))
                .andExpect(jsonPath("$._links.annonce.href", endsWith("/annonces/" + velo.getId())))
                .andExpect(jsonPath("$._templates.default.method").value("POST"))
                .andExpect(jsonPath("$._embedded.photos[0]._templates.default.method").value("DELETE"));
        mvc.perform(get(photos(velo)).accept(HAL_FORMS))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("public")))
                .andExpect(jsonPath("$._templates").doesNotExist())
                .andExpect(jsonPath("$._embedded.photos[0]._templates").doesNotExist());
    }

    @Test
    void collection_etagSuitLaVersionDeLAnnonce_304() throws Exception {
        String etag = mvc.perform(get(photos(velo)).accept(HAL))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        mvc.perform(get(photos(velo)).accept(HAL).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());

        ajouter(velo, "marie");

        mvc.perform(get(photos(velo)).accept(HAL).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk());
    }

    // ----------------------------------------------------------------- HTML

    @Test
    void html_envoiParFormulaireMultipart_303_puisPhotoAffichee() throws Exception {
        Cookie cookie = new Cookie("jeton", jetonPour("marie"));

        mvc.perform(multipart(photos(velo)).file(new MockMultipartFile("photo", "velo.png", "image/png", png))
                        .with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/annonces/" + velo.getId() + "?message=photo-ajoutee"));

        mvc.perform(get("/annonces/" + velo.getId()).accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("class=\"photo-principale\""),
                        containsString("src=\"" + photos(velo) + "/"),
                        containsString("enctype=\"multipart/form-data\""), containsString("1 sur 6"))));
        mvc.perform(get("/annonces").accept(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("class=\"carte-photo\"")));
    }

    @Test
    void html_formulaireDEnvoi_reserveAuDonneur() throws Exception {
        mvc.perform(get("/annonces/" + velo.getId()).accept(MediaType.TEXT_HTML)
                        .cookie(new Cookie("jeton", jetonPour("paul"))))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("multipart/form-data"))));
    }

    @Test
    void html_fichierAbsentOuTropVolumineux_refuse() throws Exception {
        Cookie cookie = new Cookie("jeton", jetonPour("marie"));

        mvc.perform(multipart(photos(velo)).file(new MockMultipartFile("photo", "", "application/octet-stream", new byte[0]))
                        .with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart(photos(velo))
                        .file(new MockMultipartFile("photo", "grosse.png", "image/png", Arrays.copyOf(png, Photo.TAILLE_MAX + 1)))
                        .with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML))
                .andExpect(status().isPayloadTooLarge());
    }

    /**
     * Séquence d'un navigateur : la page pose le cookie {@code XSRF-TOKEN} et l'écrit
     * dans ses formulaires, puis charge ses images avec les mêmes cookies. Ces requêtes
     * annexes ne doivent ni supprimer ni renouveler le jeton, sinon tout formulaire de
     * la page serait refusé ({@code 403}) une fois les images affichées.
     */
    @Test
    void html_chargementDesImages_neRenouvellePasLeJetonCsrf_formulaireAccepte() throws Exception {
        Cookie jeton = new Cookie("jeton", jetonPour("marie"));
        String image = chemin(ajouter(velo, "marie"));

        MvcResult page = mvc.perform(get("/annonces/" + velo.getId()).accept(MediaType.TEXT_HTML).cookie(jeton))
                .andExpect(status().isOk()).andReturn();
        Cookie xsrf = page.getResponse().getCookie(Csrf.COOKIE);
        assertThat(xsrf).isNotNull();
        assertThat(page.getResponse().getContentAsString()).contains("_csrf=" + xsrf.getValue());

        MvcResult chargement = mvc.perform(get(image).cookie(jeton, xsrf)).andExpect(status().isOk()).andReturn();
        assertThat(chargement.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .noneSatisfy(c -> assertThat(c).startsWith(Csrf.COOKIE + "="));

        mvc.perform(post(image).param("_method", "DELETE").param(Csrf.PARAMETRE, xsrf.getValue())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .cookie(jeton, xsrf).accept(MediaType.TEXT_HTML))
                .andExpect(status().isSeeOther());
    }

    @Test
    void html_suppressionParFormulaire_303() throws Exception {
        Cookie cookie = new Cookie("jeton", jetonPour("marie"));
        String image = chemin(ajouter(velo, "marie"));

        mvc.perform(post(image).param("_method", "DELETE").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/annonces/" + velo.getId() + "?message=photo-retiree"));
        mvc.perform(get(image)).andExpect(status().isNotFound());
    }
}
