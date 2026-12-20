package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.depot.DepotConversation;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Conversation;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.service.ServiceNotification;
import fr.isima.web.dons.service.evenement.MessageEnvoye;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Deux messages envoyés au même instant dans une conversation : chacun déclenche la
 * notification du destinataire, et chacune passe la vérification préalable du service
 * (aucune ne voit l'autre avant sa validation). L'unicité de la migration V7 garantit
 * qu'il ne reste qu'une notification non lue ; l'écouteur annule la seconde sans erreur.
 */
class NotificationsConcurrentesTest extends TestFonctionnelSansTransaction {

    @Autowired
    private ServiceNotification service;

    @Autowired
    private DepotConversation depotConversation;

    private Long marie;
    private Long conversation;

    @BeforeEach
    void preparer() {
        Long[] ids = enTransaction(() -> {
            Utilisateur donneuse = fabrique.utilisateur("marie");
            Utilisateur lucie = fabrique.utilisateur("lucie");
            Annonce velo = fabrique.annonce(donneuse).titre("Vélo de ville").enregistrer();
            return new Long[]{donneuse.getId(), depotConversation.save(Conversation.surAnnonce(velo, lucie)).getId()};
        });
        marie = ids[0];
        conversation = ids[1];
    }

    @Test
    void deuxNotificationsSimultanees_laBaseRefuseLaSeconde() throws Exception {
        Premiere premiere = premiereNotificationEnCours();

        CompletableFuture<Boolean> seconde = CompletableFuture.supplyAsync(
                () -> service.notifierMessage(conversation, marie));
        Thread.sleep(300);
        premiere.valider();

        assertThatThrownBy(() -> seconde.get(10, TimeUnit.SECONDS))
                .cause().isInstanceOf(DataIntegrityViolationException.class);
        assertThat(nonLues()).isEqualTo(1);
    }

    /** Par l'écouteur des messages : le doublon est annulé sans exception ni journal d'erreur. */
    @Test
    void ecouteur_doublonSimultane_annuleSansErreur() throws Exception {
        Premiere premiere = premiereNotificationEnCours();

        CompletableFuture<Void> seconde = CompletableFuture.runAsync(
                () -> service.surMessageEnvoye(new MessageEnvoye(1L, conversation, marie)));
        Thread.sleep(300);
        premiere.valider();

        seconde.get(10, TimeUnit.SECONDS);
        assertThat(nonLues()).isEqualTo(1);
    }

    /** Première notification écrite dans une transaction qui reste ouverte jusqu'à {@link Premiere#valider()}. */
    private Premiere premiereNotificationEnCours() throws InterruptedException {
        CountDownLatch ecrite = new CountDownLatch(1);
        CountDownLatch liberer = new CountDownLatch(1);
        CompletableFuture<Void> transaction = CompletableFuture.runAsync(() -> enTransaction(() -> {
            assertThat(service.notifierMessage(conversation, marie)).isTrue();
            ecrite.countDown();
            attendre(liberer);
        }));
        assertThat(ecrite.await(10, TimeUnit.SECONDS)).isTrue();
        return new Premiere(liberer, transaction);
    }

    private record Premiere(CountDownLatch liberer, CompletableFuture<Void> transaction) {

        /** Laisse la première transaction se terminer, et attend sa validation. */
        void valider() throws Exception {
            liberer.countDown();
            transaction.get(10, TimeUnit.SECONDS);
        }
    }

    private int nonLues() {
        return jdbc.queryForObject("select count(*) from notification where lue = false", Integer.class);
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
