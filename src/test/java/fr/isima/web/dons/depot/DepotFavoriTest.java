package fr.isima.web.dons.depot;

import fr.isima.web.dons.FabriqueDonnees;
import fr.isima.web.dons.config.ConfigurationJpa;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Favori;
import fr.isima.web.dons.domaine.FavoriId;
import fr.isima.web.dons.domaine.Utilisateur;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({ConfigurationJpa.class, FabriqueDonnees.class})
class DepotFavoriTest {

    @Autowired
    private DepotFavori depot;

    @Autowired
    private FabriqueDonnees fabrique;

    private Utilisateur lucie;
    private Annonce velo;
    private Annonce table;

    @BeforeEach
    void preparer() {
        Utilisateur marie = fabrique.utilisateur("marie");
        lucie = fabrique.utilisateur("lucie");
        velo = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
        table = fabrique.annonce(marie).titre("Table basse").enregistrer();
        fabrique.synchroniser();
    }

    /** Favori construit sur des références gérées, comme le fera le service. */
    private Favori favori(Utilisateur utilisateur, Annonce annonce) {
        return new Favori(fabrique.reference(Utilisateur.class, utilisateur.getId()),
                fabrique.reference(Annonce.class, annonce.getId()));
    }

    @Test
    void enregistrer_premierAjout_insertionUnique() {
        depot.saveAndFlush(favori(lucie, velo));

        FavoriId cle = new FavoriId(lucie.getId(), velo.getId());
        assertThat(depot.existsById(cle)).isTrue();
        assertThat(depot.findById(cle)).get().extracting(Favori::getDateAjout).isNotNull();
        assertThat(depot.count()).isEqualTo(1);
    }

    @Test
    void cleComposite_secondAjoutIdentique_refuseParLaBase() {
        depot.saveAndFlush(favori(lucie, velo));
        fabrique.synchroniser();

        assertThatThrownBy(() -> depot.saveAndFlush(favori(lucie, velo)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void suppression_repetee_idempotente() {
        depot.saveAndFlush(favori(lucie, velo));
        FavoriId cle = new FavoriId(lucie.getId(), velo.getId());

        depot.deleteById(cle);
        depot.flush();
        depot.deleteById(cle);
        depot.flush();

        assertThat(depot.existsById(cle)).isFalse();
    }

    @Test
    void annoncesEnFavori_parmiUnePage() {
        depot.saveAndFlush(favori(lucie, velo));

        assertThat(depot.findAnnonceIdsEnFavori(lucie.getId(), List.of(velo.getId(), table.getId())))
                .containsExactly(velo.getId());
        assertThat(depot.findByIdUtilisateurId(lucie.getId(), PageRequest.of(0, 10)).getContent())
                .extracting(f -> f.getAnnonce().getTitre()).containsExactly("Vélo de ville");
    }
}
