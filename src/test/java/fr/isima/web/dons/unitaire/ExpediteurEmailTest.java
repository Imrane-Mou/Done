package fr.isima.web.dons.unitaire;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.Conversation;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.Notification;
import fr.isima.web.dons.domaine.RechercheSauvegardee;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import fr.isima.web.dons.service.ExpediteurEmail;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Contenu du courriel envoyé pour chaque type de notification. */
@ExtendWith(MockitoExtension.class)
class ExpediteurEmailTest {

    private static final Instant MAINTENANT = Instant.parse("2026-12-03T10:00:00Z");
    private static final String URL_BASE = "https://dons.exemple.fr";

    @Mock
    private JavaMailSender courrier;

    private ExpediteurEmail expediteur;
    private Utilisateur marie;
    private Utilisateur lucie;
    private Annonce annonce;

    @BeforeEach
    void preparer() {
        expediteur = new ExpediteurEmail(courrier, "dons@exemple.fr", URL_BASE);
        marie = avecId(new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie"), 1L);
        lucie = avecId(new Utilisateur("lucie", "lucie@exemple.fr", "hash", "Lucie"), 2L);
        annonce = avecId(new Annonce(marie, "Vélo de ville", "Cadre acier, freins à changer", Etat.A_REPARER,
                new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, new Categorie("Divers", null, null)), 42L);
    }

    private static <T> T avecId(T entite, Long id) {
        ReflectionTestUtils.setField(entite, "id", id);
        return entite;
    }

    private Notification nouvelleAnnonce() {
        CritereRecherche criteres = new CritereRecherche();
        criteres.setDepartement("63");
        RechercheSauvegardee recherche = avecId(
                new RechercheSauvegardee(lucie, "Vélos 63", criteres, MAINTENANT), 10L);
        return Notification.nouvelleAnnonce(recherche, annonce);
    }

    private SimpleMailMessage courrierEnvoye() {
        ArgumentCaptor<SimpleMailMessage> capture = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(courrier).send(capture.capture());
        return capture.getValue();
    }

    @Test
    void nouvelleAnnonce_courrierAdresseAuDestinataireAvecLeLienDeLAnnonce() {
        expediteur.expedier(nouvelleAnnonce());

        SimpleMailMessage message = courrierEnvoye();
        assertThat(message.getFrom()).isEqualTo("dons@exemple.fr");
        assertThat(message.getTo()).containsExactly("lucie@exemple.fr");
        assertThat(message.getSubject()).contains("Vélos 63");
        assertThat(message.getText())
                .contains("Lucie")
                .contains("Vélo de ville")
                .contains(URL_BASE + "/annonces/42");
    }

    @Test
    void annonceReservee_courrierAuBeneficiaireAvecLeLienDeLAnnonce() {
        expediteur.expedier(Notification.annonceReservee(lucie, annonce));

        SimpleMailMessage message = courrierEnvoye();
        assertThat(message.getTo()).containsExactly("lucie@exemple.fr");
        assertThat(message.getSubject()).containsIgnoringCase("réservée").contains("Vélo de ville");
        assertThat(message.getText())
                .contains("Lucie")
                .contains(URL_BASE + "/annonces/42");
    }

    @Test
    void nouveauMessage_courrierAdresseAuDestinataireAvecLeLienDeLaConversation() {
        Conversation conversation = avecId(Conversation.surAnnonce(annonce, lucie), 7L);

        expediteur.expedier(Notification.nouveauMessage(marie, conversation));

        SimpleMailMessage message = courrierEnvoye();
        assertThat(message.getTo()).containsExactly("marie@exemple.fr");
        assertThat(message.getSubject()).containsIgnoringCase("message");
        assertThat(message.getText())
                .contains("Marie")
                .contains(URL_BASE + "/conversations/7");
    }

    @Test
    void urlDeBaseTermineeParUneBarre_pasDeDoubleBarreDansLeLien() {
        expediteur = new ExpediteurEmail(courrier, "dons@exemple.fr", URL_BASE + "/");

        expediteur.expedier(nouvelleAnnonce());

        assertThat(courrierEnvoye().getText())
                .contains(URL_BASE + "/annonces/42")
                .doesNotContain("//annonces");
    }

    @Test
    void serveurDeCourrierIndisponible_aucuneExceptionNeRemonte() {
        doThrow(new MailSendException("connexion refusée")).when(courrier).send(any(SimpleMailMessage.class));

        assertThatCode(() -> expediteur.expedier(nouvelleAnnonce())).doesNotThrowAnyException();
    }

    @Test
    void destinataireSansAdresse_aucunCourrierEnvoye() {
        ReflectionTestUtils.setField(lucie, "email", null);

        expediteur.expedier(nouvelleAnnonce());

        verifyNoInteractions(courrier);
    }

    /** Dans une transaction, le courriel part après la validation, jamais avant. */
    @Test
    void dansUneTransaction_envoiApresValidation() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            expediteur.expedier(Notification.annonceReservee(lucie, annonce));
            verifyNoInteractions(courrier);

            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        assertThat(courrierEnvoye().getTo()).containsExactly("lucie@exemple.fr");
    }

    /** Transaction annulée (doublon refusé, échec d'une notification suivante) : aucun courriel. */
    @Test
    void transactionAnnulee_aucunCourriel() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            expediteur.expedier(Notification.annonceReservee(lucie, annonce));
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        verifyNoInteractions(courrier);
    }
}
