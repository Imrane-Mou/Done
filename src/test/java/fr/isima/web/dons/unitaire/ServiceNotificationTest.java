package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.depot.DepotAnnonce;
import fr.isima.web.dons.depot.DepotNotification;
import fr.isima.web.dons.depot.DepotRechercheSauvegardee;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.Notification;
import fr.isima.web.dons.domaine.RechercheSauvegardee;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.TypeNotification;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import fr.isima.web.dons.service.ExpediteurNotification;
import fr.isima.web.dons.service.ServiceNotification;
import fr.isima.web.dons.service.evenement.AnnoncePubliee;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Règles du moteur de notification : notifications actives sur la recherche
 * <b>et</b> sur le compte, donneur exclu, pas de doublon, correspondance évaluée
 * par la Specification de recherche.
 */
@ExtendWith(MockitoExtension.class)
class ServiceNotificationTest {

    private static final Instant MAINTENANT = Instant.parse("2026-11-27T10:00:00Z");

    @Mock
    private DepotNotification depot;
    @Mock
    private DepotRechercheSauvegardee depotRecherche;
    @Mock
    private DepotAnnonce depotAnnonce;
    @Mock
    private ExpediteurNotification expediteur;
    @Mock
    private fr.isima.web.dons.depot.DepotConversation depotConversation;
    @Mock
    private fr.isima.web.dons.depot.DepotUtilisateur depotUtilisateur;

    private ServiceNotification service;
    private Utilisateur marie;
    private Utilisateur lucie;
    private Annonce annonce;

    @BeforeEach
    void preparer() {
        service = new ServiceNotification(depot, depotRecherche, depotAnnonce, depotConversation, depotUtilisateur,
                expediteur, Clock.fixed(MAINTENANT, ZoneOffset.UTC));
        marie = avecId(new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie"), 1L);
        lucie = avecId(new Utilisateur("lucie", "lucie@exemple.fr", "hash", "Lucie"), 2L);
        annonce = avecId(new Annonce(marie, "Vélo de ville", "Cadre acier, freins à changer", Etat.A_REPARER,
                new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, new Categorie("Divers", null, null)), 42L);
        annonce.changerStatut(StatutAnnonce.PUBLIEE, MAINTENANT);
        lenient().when(depotAnnonce.findById(42L)).thenReturn(Optional.of(annonce));
        lenient().when(depotAnnonce.exists(any(Specification.class))).thenReturn(true);
        lenient().when(depot.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private static <T> T avecId(T entite, Long id) {
        ReflectionTestUtils.setField(entite, "id", id);
        return entite;
    }

    private RechercheSauvegardee recherche(Utilisateur proprietaire, long id) {
        CritereRecherche criteres = new CritereRecherche();
        criteres.setDepartement("63");
        return avecId(new RechercheSauvegardee(proprietaire, "Vélos 63", criteres, MAINTENANT.minusSeconds(3600)), id);
    }

    private void candidates(RechercheSauvegardee... recherches) {
        when(depotRecherche.findCandidatesPourNotification(anyLong())).thenReturn(List.of(recherches));
    }

    @Test
    void rechercheEtCompteActifs_notificationCreeeEtExpediee() {
        candidates(recherche(lucie, 10L));

        assertThat(service.notifierPourAnnonce(42L)).isEqualTo(1);

        ArgumentCaptor<Notification> capture = ArgumentCaptor.forClass(Notification.class);
        verify(depot).save(capture.capture());
        assertThat(capture.getValue().getType()).isEqualTo(TypeNotification.NOUVELLE_ANNONCE_RECHERCHE);
        assertThat(capture.getValue().getDestinataire()).isEqualTo(lucie);
        assertThat(capture.getValue().getAnnonce()).isEqualTo(annonce);
        verify(expediteur).expedier(capture.getValue());
    }

    @Test
    void notificationsDesactiveesSurLaRecherche_aucune() {
        RechercheSauvegardee recherche = recherche(lucie, 10L);
        recherche.activerNotifications(false);
        candidates(recherche);

        assertThat(service.notifierPourAnnonce(42L)).isZero();
        verify(depot, never()).save(any());
    }

    @Test
    void notificationsDesactiveesSurLeCompte_aucune() {
        lucie.activerNotifications(false);
        candidates(recherche(lucie, 10L));

        assertThat(service.notifierPourAnnonce(42L)).isZero();
        verify(depot, never()).save(any());
    }

    @Test
    void proprietaireDeLaRechercheEstLeDonneur_aucune() {
        candidates(recherche(marie, 10L));

        assertThat(service.notifierPourAnnonce(42L)).isZero();
        verify(depot, never()).save(any());
    }

    @Test
    void dejaNotifiee_pasDeDoublon() {
        candidates(recherche(lucie, 10L));
        when(depot.existsByDestinataireIdAndRechercheIdAndAnnonceId(2L, 10L, 42L)).thenReturn(true);

        assertThat(service.notifierPourAnnonce(42L)).isZero();
        verify(depot, never()).save(any());
    }

    @Test
    void annonceNeCorrespondPasAuxCriteres_aucune() {
        candidates(recherche(lucie, 10L));
        when(depotAnnonce.exists(any(Specification.class))).thenReturn(false);

        assertThat(service.notifierPourAnnonce(42L)).isZero();
        verify(depot, never()).save(any());
    }

    @Test
    void plusieursRecherches_uneNotificationParRechercheCorrespondante() {
        Utilisateur karim = avecId(new Utilisateur("karim", "karim@exemple.fr", "hash", "Karim"), 3L);
        candidates(recherche(lucie, 10L), recherche(karim, 11L), recherche(lucie, 12L));

        assertThat(service.notifierPourAnnonce(42L)).isEqualTo(3);
    }

    @Test
    void annonceReservee_lebeneficiaireEstNotifieEtLeCourrierExpedie() {
        avecId(lucie, 2L);
        when(depotUtilisateur.findById(2L)).thenReturn(Optional.of(lucie));

        assertThat(service.notifierReservation(42L, 2L)).isTrue();

        ArgumentCaptor<Notification> capture = ArgumentCaptor.forClass(Notification.class);
        verify(depot).save(capture.capture());
        assertThat(capture.getValue().getType()).isEqualTo(TypeNotification.ANNONCE_RESERVEE);
        assertThat(capture.getValue().getDestinataire()).isEqualTo(lucie);
        assertThat(capture.getValue().getAnnonce()).isEqualTo(annonce);
        verify(expediteur).expedier(capture.getValue());
    }

    @Test
    void annonceReservee_notificationsDuCompteDesactivees_aucune() {
        lucie.activerNotifications(false);
        when(depotUtilisateur.findById(2L)).thenReturn(Optional.of(lucie));

        assertThat(service.notifierReservation(42L, 2L)).isFalse();
        verify(depot, never()).save(any());
    }

    @Test
    void ecouteurReservation_echecJournaliseSansAnnulerLaReservation() {
        when(depotAnnonce.findById(42L)).thenThrow(new IllegalStateException("base indisponible"));

        assertThatCode(() -> service.surAnnonceReservee(
                new fr.isima.web.dons.service.evenement.AnnonceReservee(42L, 2L))).doesNotThrowAnyException();
    }

    @Test
    void annonceDisparue_aucune() {
        when(depotAnnonce.findById(7L)).thenReturn(Optional.empty());
        assertThat(service.notifierPourAnnonce(7L)).isZero();
    }

    @Test
    void ecouteur_echecJournaliseSansAnnulerLaPublication() {
        when(depotAnnonce.findById(42L)).thenThrow(new IllegalStateException("base indisponible"));

        assertThatCode(() -> service.surAnnoncePubliee(new AnnoncePubliee(42L, 1L))).doesNotThrowAnyException();
    }

    @Test
    void rattrapage_rejoueEtMarqueLaRechercheVerifiee() {
        RechercheSauvegardee recherche = recherche(lucie, 10L);
        when(depotRecherche.findActivesPourRattrapage()).thenReturn(List.of(recherche));
        when(depotAnnonce.findAll(any(Specification.class))).thenReturn(List.of(annonce));

        assertThat(service.rattraper()).isEqualTo(1);
        assertThat(recherche.getDerniereVerification()).isEqualTo(MAINTENANT);
    }
}
