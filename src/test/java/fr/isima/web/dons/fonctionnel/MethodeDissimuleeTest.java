package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.depot.DepotAnnonce;
import fr.isima.web.dons.depot.DepotLot;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.StatutLot;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code _method} : un formulaire HTML (POST) atteint les mêmes URL et les mêmes
 * méthodes HTTP que l'API ({@code DELETE}, {@code PUT}, {@code PATCH}).
 */
class MethodeDissimuleeTest extends TestFonctionnelBase {

    @Autowired
    private DepotAnnonce depotAnnonce;

    @Autowired
    private DepotLot depotLot;

    private Cookie cookie;
    private Annonce annonce;
    private Lot lot;

    @BeforeEach
    void preparer() {
        Utilisateur marie = fabrique.utilisateur("marie");
        annonce = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
        lot = fabrique.lot(marie, "Lot de Marie");
        fabrique.synchroniser();
        cookie = new Cookie("jeton", jetonPour("marie"));
    }

    private void formulaire(String url, String methode, String... champs) throws Exception {
        var requete = post(url).with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("_method", methode).param("_etag", "*");
        for (int i = 0; i < champs.length; i += 2) {
            requete.param(champs[i], champs[i + 1]);
        }
        mvc.perform(requete).andExpect(status().isSeeOther());
    }

    @Test
    void delete_annonceRetireeEffectivement() throws Exception {
        formulaire("/annonces/" + annonce.getId(), "DELETE");
        assertThat(depotAnnonce.findById(annonce.getId()).orElseThrow().getStatut()).isEqualTo(StatutAnnonce.RETIREE);
    }

    @Test
    void delete_lotRetireEffectivement() throws Exception {
        formulaire("/lots/" + lot.getId(), "DELETE");
        assertThat(depotLot.findById(lot.getId()).orElseThrow().getStatut()).isEqualTo(StatutLot.RETIRE);
    }

    @Test
    void put_lotRemplace() throws Exception {
        formulaire("/lots/" + lot.getId(), "PUT", "titre", "Lot renommé par formulaire");
        assertThat(depotLot.findById(lot.getId()).orElseThrow().getTitre()).isEqualTo("Lot renommé par formulaire");
    }

    @Test
    void patch_statutModifie() throws Exception {
        formulaire("/annonces/" + annonce.getId(), "PATCH", "statut", "RESERVEE");
        assertThat(depotAnnonce.findById(annonce.getId()).orElseThrow().getStatut()).isEqualTo(StatutAnnonce.RESERVEE);
    }
}
