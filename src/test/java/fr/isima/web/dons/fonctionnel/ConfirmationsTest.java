package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.depot.DepotNotification;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.domaine.Notification;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import org.hamcrest.Matcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.regex.Pattern;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Actions irréversibles des pages HTML (retrait, suppression, vidage) : le formulaire n'est
 * proposé qu'après ouverture d'un {@code <details>}, sans script, donc avec la politique de
 * sécurité du contenu stricte.
 */
class ConfirmationsTest extends TestFonctionnelBase {

    @Autowired
    private DepotNotification depotNotification;

    private Annonce velo;
    private Lot lot;

    @BeforeEach
    void preparer() {
        Utilisateur marie = fabrique.utilisateur("marie");
        Utilisateur lucie = fabrique.utilisateur("lucie");
        velo = fabrique.annonce(marie).titre("Vélo de ville").statut(StatutAnnonce.PUBLIEE).enregistrer();
        lot = fabrique.lot(marie, "Lot cuisine");
        fabrique.recherche(lucie, "Vélos", new CritereRecherche());
        depotNotification.save(Notification.annonceReservee(lucie, velo));
        fabrique.synchroniser();
    }

    /** Le résumé porte le libellé de l'action ; le formulaire DELETE est dans le même {@code <details>}. */
    private static Matcher<String> confirmation(String libelle) {
        String dansLeDetails = "(?:(?!</details>).)*";
        return matchesPattern(Pattern.compile("(?s).*<details class=\"confirmation\">\\s*"
                + "<summary class=\"bouton danger[^\"]*\">" + Pattern.quote(libelle) + "</summary>"
                + dansLeDetails + "name=\"_method\" value=\"DELETE\"" + dansLeDetails + "</details>.*"));
    }

    private String page(String url, String pseudo) throws Exception {
        return mvc.perform(get(url).accept(MediaType.TEXT_HTML).header(HttpHeaders.AUTHORIZATION, bearer(pseudo)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void annonce_retraitEtSuppressionDePhoto() throws Exception {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", png);
        mvc.perform(post("/annonces/" + velo.getId() + "/photos").header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType(MediaType.IMAGE_PNG).content(png.toByteArray()).accept("application/hal+json"))
                .andExpect(status().isCreated());

        mvc.perform(get("/annonces/" + velo.getId()).accept(MediaType.TEXT_HTML)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(content().string(allOf(confirmation("Retirer l'annonce"), confirmation("Supprimer"))));
    }

    @Test
    void lot_retrait() throws Exception {
        org.hamcrest.MatcherAssert.assertThat(page("/lots/" + lot.getId(), "marie"), confirmation("Retirer le lot"));
    }

    @Test
    void rechercheSauvegardee_suppression() throws Exception {
        org.hamcrest.MatcherAssert.assertThat(page("/moi/recherches", "lucie"), confirmation("Supprimer"));
    }

    @Test
    void notifications_vidage() throws Exception {
        org.hamcrest.MatcherAssert.assertThat(page("/moi/notifications", "lucie"), confirmation("Vider mes notifications"));
    }
}
