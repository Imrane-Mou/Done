package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.Role;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.service.DonneesCategorie;
import fr.isima.web.dons.service.ServiceCategorie;
import fr.isima.web.dons.service.VersionAttendue;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Deux administrateurs modifient la hiérarchie en même temps : A sous B et B sous A.
 * Chacune des deux écritures, seule, est valide ; ensemble, elles formeraient un cycle
 * que la base ne peut pas détecter (elle n'interdit que A sous A). Les verrous posés par
 * {@link ServiceCategorie} sérialisent les deux transactions : la seconde voit l'effet de
 * la première et est refusée.
 * <p>
 * La première transaction garde ses verrous jusqu'à ce que le test la libère, après avoir
 * lancé la seconde : sans verrou, la seconde lirait l'état d'avant et réussirait aussi.
 */
class HierarchieConcurrenteTest extends TestFonctionnelSansTransaction {

    @Autowired
    private ServiceCategorie service;

    @Test
    void deuxRattachementsCroises_leSecondEstRefuse_aucunCycle() throws Exception {
        Long admin = enTransaction(() -> {
            Utilisateur alice = fabrique.utilisateur("alice");
            alice.ajouterRole(Role.ADMIN);
            return alice.getId();
        });
        Long a = enTransaction(() -> fabrique.nouvelleCategorie("Catégorie A", null).getId());
        Long b = enTransaction(() -> fabrique.nouvelleCategorie("Catégorie B", null).getId());

        CountDownLatch premiereEcrite = new CountDownLatch(1);
        CountDownLatch liberer = new CountDownLatch(1);
        CompletableFuture<Void> premiere = CompletableFuture.runAsync(() -> enTransaction(() -> {
            service.remplacer(b, admin, VersionAttendue.QUELCONQUE, new DonneesCategorie("Catégorie B", null, a, true));
            premiereEcrite.countDown();
            attendre(liberer);
        }));
        assertThat(premiereEcrite.await(10, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<Void> seconde = CompletableFuture.runAsync(() -> enTransaction(() -> {
            service.remplacer(a, admin, VersionAttendue.QUELCONQUE, new DonneesCategorie("Catégorie A", null, b, true));
        }));
        // La seconde est bloquée sur le verrou de A tant que la première n'est pas validée.
        Thread.sleep(300);
        assertThat(seconde).isNotDone();
        liberer.countDown();

        premiere.get(10, TimeUnit.SECONDS);
        assertThatThrownBy(() -> seconde.get(10, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .cause().isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("catégorie principale");

        assertThat(parente(b)).isEqualTo(a);
        assertThat(parente(a)).isNull();
    }

    @Test
    void creationSousUneCategorieQuiDevientSousCategorie_refusee() throws Exception {
        Long admin = enTransaction(() -> {
            Utilisateur alice = fabrique.utilisateur("alice");
            alice.ajouterRole(Role.ADMIN);
            return alice.getId();
        });
        Long a = enTransaction(() -> fabrique.nouvelleCategorie("Catégorie A", null).getId());
        Long b = enTransaction(() -> fabrique.nouvelleCategorie("Catégorie B", null).getId());

        CountDownLatch premiereEcrite = new CountDownLatch(1);
        CountDownLatch liberer = new CountDownLatch(1);
        // A passe sous B…
        CompletableFuture<Void> premiere = CompletableFuture.runAsync(() -> enTransaction(() -> {
            service.remplacer(a, admin, VersionAttendue.QUELCONQUE, new DonneesCategorie("Catégorie A", null, b, true));
            premiereEcrite.countDown();
            attendre(liberer);
        }));
        assertThat(premiereEcrite.await(10, TimeUnit.SECONDS)).isTrue();
        // … pendant qu'un autre administrateur crée une sous-catégorie de A (trois niveaux).
        CompletableFuture<Categorie> seconde = CompletableFuture.supplyAsync(() -> enTransaction(() ->
                service.creer(admin, new DonneesCategorie("Catégorie C", null, a, true))));
        Thread.sleep(300);
        assertThat(seconde).isNotDone();
        liberer.countDown();

        premiere.get(10, TimeUnit.SECONDS);
        assertThatThrownBy(() -> seconde.get(10, TimeUnit.SECONDS))
                .cause().isInstanceOf(RegleMetierException.class);
        assertThat(jdbc.queryForObject("select count(*) from categorie where nom = 'Catégorie C'", Integer.class))
                .isZero();
    }

    private Long parente(Long id) {
        return jdbc.queryForObject("select categorie_parent_id from categorie where id = ?", Long.class, id);
    }

    private static void attendre(CountDownLatch verrou) {
        try {
            assertThat(verrou.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
