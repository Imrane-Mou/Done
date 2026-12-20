package fr.isima.web.dons.depot;

import fr.isima.web.dons.FabriqueDonnees;
import fr.isima.web.dons.config.ConfigurationJpa;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Role;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceUnitUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Les rôles d'un membre ne sont chargés que lorsqu'on en a besoin : afficher le donneur
 * d'une annonce ne les lit pas ; l'authentification les obtient avec le compte, en une
 * requête.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({ConfigurationJpa.class, FabriqueDonnees.class})
class DepotUtilisateurTest {

    @Autowired
    private DepotUtilisateur depot;

    @Autowired
    private DepotAnnonce depotAnnonce;

    @Autowired
    private FabriqueDonnees fabrique;

    @Autowired
    private EntityManager em;

    private Long annonceId;

    @BeforeEach
    void preparer() {
        Utilisateur marie = fabrique.utilisateur("marie");
        marie.ajouterRole(Role.ADMIN);
        annonceId = fabrique.annonce(marie).titre("Vélo de ville").enregistrer().getId();
        fabrique.synchroniser();
    }

    private PersistenceUnitUtil unite() {
        return em.getEntityManagerFactory().getPersistenceUnitUtil();
    }

    @Test
    void donneurDUneAnnonce_rolesNonCharges() {
        Annonce annonce = depotAnnonce.findById(annonceId).orElseThrow();

        Utilisateur donneur = annonce.getDonneur();
        assertThat(donneur.getPseudo()).isEqualTo("marie");
        assertThat(unite().isLoaded(donneur, "roles")).isFalse();
        // Chargés à la demande, dans la transaction.
        assertThat(donneur.estAdministrateur()).isTrue();
        assertThat(unite().isLoaded(donneur, "roles")).isTrue();
    }

    @Test
    void authentification_compteEtRolesEnUneRequete() {
        Utilisateur marie = depot.findAvecRolesByPseudo("marie").orElseThrow();

        assertThat(unite().isLoaded(marie, "roles")).isTrue();
        assertThat(marie.getRoles()).containsExactlyInAnyOrder(Role.UTILISATEUR, Role.ADMIN);
        assertThat(depot.findAvecRolesByPseudo("inconnu")).isEmpty();
    }
}
