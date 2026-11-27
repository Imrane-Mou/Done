package fr.isima.web.dons.depot;

import fr.isima.web.dons.FabriqueDonnees;
import fr.isima.web.dons.config.ConfigurationJpa;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.RechercheSauvegardee;
import fr.isima.web.dons.domaine.Utilisateur;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/** Sélection en base des recherches à notifier (les deux interrupteurs, donneur exclu). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({ConfigurationJpa.class, FabriqueDonnees.class})
class DepotRechercheSauvegardeeTest {

    @Autowired
    private DepotRechercheSauvegardee depot;

    @Autowired
    private FabriqueDonnees fabrique;

    @Test
    void candidates_filtreLesInterrupteursEtExclutLeDonneur() {
        Utilisateur marie = fabrique.utilisateur("marie");
        Utilisateur lucie = fabrique.utilisateur("lucie");
        Utilisateur karim = fabrique.utilisateur("karim");
        karim.activerNotifications(false);

        fabrique.recherche(marie, "Celle du donneur", new CritereRecherche());
        RechercheSauvegardee active = fabrique.recherche(lucie, "Active", new CritereRecherche());
        fabrique.recherche(lucie, "Coupée", new CritereRecherche()).activerNotifications(false);
        fabrique.recherche(karim, "Compte coupé", new CritereRecherche());
        fabrique.synchroniser();

        assertThat(depot.findCandidatesPourNotification(marie.getId()))
                .extracting(RechercheSauvegardee::getId).containsExactly(active.getId());
        assertThat(depot.findActivesPourRattrapage())
                .extracting(RechercheSauvegardee::getNom).containsExactlyInAnyOrder("Celle du donneur", "Active");
    }
}
