package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.MotifSignalement;
import fr.isima.web.dons.domaine.Signalement;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.service.DoublonException;
import fr.isima.web.dons.service.ServiceSignalement;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Deux signalements identiques envoyés en même temps (double clic, deux onglets) : chacun
 * passe la vérification préalable du service, car aucun ne voit l'autre avant sa validation.
 * La contrainte d'unicité de la base ({@code uk_signalement_annonce_en_attente}) refuse le
 * second, qui aboutit à {@code 409} comme le doublon détecté par le service.
 */
class SignalementsConcurrentsTest extends TestFonctionnelSansTransaction {

    @Autowired
    private ServiceSignalement service;

    @Test
    void deuxSignalementsSimultanesDuMemeMembre_laBaseRefuseLeSecond() throws Exception {
        Long[] ids = enTransaction(() -> {
            Utilisateur marie = fabrique.utilisateur("marie");
            Utilisateur lucie = fabrique.utilisateur("lucie");
            Annonce velo = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
            return new Long[]{lucie.getId(), velo.getId()};
        });
        Long lucie = ids[0];
        Long velo = ids[1];

        CountDownLatch premierEcrit = new CountDownLatch(1);
        CountDownLatch liberer = new CountDownLatch(1);
        CompletableFuture<Void> premier = CompletableFuture.runAsync(() -> enTransaction(() -> {
            service.signalerAnnonce(lucie, velo, MotifSignalement.SPAM, null);
            premierEcrit.countDown();
            attendre(liberer);
        }));
        assertThat(premierEcrit.await(10, TimeUnit.SECONDS)).isTrue();

        // Le premier signalement est écrit mais pas validé : invisible pour le second.
        CompletableFuture<Signalement> second = CompletableFuture.supplyAsync(() -> enTransaction(() ->
                service.signalerAnnonce(lucie, velo, MotifSignalement.ARNAQUE, null)));
        Thread.sleep(300);
        liberer.countDown();

        premier.get(10, TimeUnit.SECONDS);
        assertThatThrownBy(() -> second.get(10, TimeUnit.SECONDS))
                .cause()
                .as("refus par la contrainte SQL, pas par la vérification préalable du service")
                .isInstanceOf(DataIntegrityViolationException.class)
                .isNotInstanceOf(DoublonException.class);
        assertThat(compter("signalement")).isEqualTo(1);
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
