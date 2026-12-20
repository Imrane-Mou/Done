package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.depot.DepotAnnonce;
import fr.isima.web.dons.depot.DepotLot;
import fr.isima.web.dons.depot.DepotUtilisateur;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.StatutLot;
import fr.isima.web.dons.domaine.TransitionInterditeException;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import fr.isima.web.dons.service.AccesRefuseException;
import fr.isima.web.dons.service.ServiceAnnonce;
import fr.isima.web.dons.service.ServiceLot;
import fr.isima.web.dons.service.VersionAttendue;
import fr.isima.web.dons.service.VersionPerimeeException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ServiceLotTest {

    private static final Instant MAINTENANT = Instant.parse("2026-11-27T10:00:00Z");

    @Mock
    private DepotLot depot;
    @Mock
    private DepotAnnonce depotAnnonce;
    @Mock
    private DepotUtilisateur depotUtilisateur;
    @Mock
    private ServiceAnnonce serviceAnnonce;

    private ServiceLot service;
    private Utilisateur marie;
    private Utilisateur paul;
    private Lot lotDeMarie;
    private long prochainId = 100;

    @BeforeEach
    void preparer() {
        service = new ServiceLot(depot, depotAnnonce, depotUtilisateur, serviceAnnonce,
                Clock.fixed(MAINTENANT, ZoneOffset.UTC));
        marie = avecId(new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie"), 1L);
        paul = avecId(new Utilisateur("paul", "paul@exemple.fr", "hash", "Paul"), 2L);
        lotDeMarie = avecId(new Lot(marie, "Équipement de cuisine", null), 10L);
        ReflectionTestUtils.setField(lotDeMarie, "version", 4L);
        lenient().when(depot.findAvecDonneurById(10L)).thenReturn(Optional.of(lotDeMarie));
        lenient().when(depot.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(depot.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(depotUtilisateur.findById(1L)).thenReturn(Optional.of(marie));
    }

    private static <T> T avecId(T entite, Long id) {
        ReflectionTestUtils.setField(entite, "id", id);
        return entite;
    }

    private Annonce annonce(Utilisateur donneur, StatutAnnonce statut) {
        Annonce annonce = avecId(new Annonce(donneur, "Objet " + prochainId, "Description de l'objet",
                Etat.BON_ETAT, new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, new Categorie("Divers", null, null)), prochainId++);
        if (statut != StatutAnnonce.BROUILLON) {
            annonce.changerStatut(StatutAnnonce.PUBLIEE, MAINTENANT);
            annonce.changerStatut(statut, MAINTENANT);
        }
        lenient().when(serviceAnnonce.consulter(annonce.getId(), 1L)).thenReturn(annonce);
        return annonce;
    }

    @Test
    void rattacher_annonceDUnAutreDonneur_regleMetier422() {
        Annonce annonceDePaul = annonce(paul, StatutAnnonce.PUBLIEE);

        assertThatThrownBy(() -> service.rattacher(10L, annonceDePaul.getId(), 1L))
                .isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("propre donneur");
        assertThat(lotDeMarie.getAnnonces()).isEmpty();
        assertThat(annonceDePaul.getLot()).isNull();
    }

    @Test
    void creer_avecUneAnnonceDAutrui_regleMetier() {
        Annonce annonceDePaul = annonce(paul, StatutAnnonce.PUBLIEE);

        assertThatThrownBy(() -> service.creer(1L, "Lot mélangé", null, List.of(annonceDePaul.getId())))
                .isInstanceOf(RegleMetierException.class);
    }

    @Test
    void rattacher_annonceDuDonneur_invariantRespecte_etIdempotent() {
        Annonce annonce = annonce(marie, StatutAnnonce.PUBLIEE);

        service.rattacher(10L, annonce.getId(), 1L);
        service.rattacher(10L, annonce.getId(), 1L);

        assertThat(lotDeMarie.getAnnonces()).containsExactly(annonce);
        assertThat(annonce.getLot()).isSameAs(lotDeMarie);
        assertThat(lotDeMarie.getAnnonces()).allMatch(a -> a.estDonneePar(lotDeMarie.getDonneur().getId()));
    }

    @Test
    void rattacher_annonceDejaDansUnAutreLot_regleMetier() {
        Annonce annonce = annonce(marie, StatutAnnonce.PUBLIEE);
        avecId(new Lot(marie, "Autre lot de Marie", null), 11L).rattacher(annonce);

        assertThatThrownBy(() -> service.rattacher(10L, annonce.getId(), 1L))
                .isInstanceOf(RegleMetierException.class).hasMessageContaining("autre lot");
    }

    @Test
    void rattacher_annonceDonnee_regleMetier() {
        Annonce annonce = annonce(marie, StatutAnnonce.RESERVEE);
        annonce.changerStatut(StatutAnnonce.DONNEE, MAINTENANT);

        assertThatThrownBy(() -> service.rattacher(10L, annonce.getId(), 1L)).isInstanceOf(RegleMetierException.class);
    }

    @Test
    void rattacher_parUnAutreQueLeDonneurDuLot_accesRefuse() {
        Annonce annonce = annonce(marie, StatutAnnonce.PUBLIEE);
        assertThatThrownBy(() -> service.rattacher(10L, annonce.getId(), 2L)).isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void reserverLeLot_reserveSesAnnoncesPubliees() {
        Annonce publiee = annonce(marie, StatutAnnonce.PUBLIEE);
        Annonce brouillon = annonce(marie, StatutAnnonce.BROUILLON);
        lotDeMarie.rattacher(publiee);
        lotDeMarie.rattacher(brouillon);

        service.modifierPartiellement(10L, 1L, VersionAttendue.QUELCONQUE, null, null, StatutLot.RESERVE);

        assertThat(lotDeMarie.getStatut()).isEqualTo(StatutLot.RESERVE);
        assertThat(publiee.getStatut()).isEqualTo(StatutAnnonce.RESERVEE);
        assertThat(brouillon.getStatut()).isEqualTo(StatutAnnonce.BROUILLON);
    }

    @Test
    void donnerLeLot_donneSesAnnoncesReservees_puisLotClos() {
        Annonce annonce = annonce(marie, StatutAnnonce.PUBLIEE);
        lotDeMarie.rattacher(annonce);
        service.modifierPartiellement(10L, 1L, VersionAttendue.QUELCONQUE, null, null, StatutLot.RESERVE);

        service.modifierPartiellement(10L, 1L, VersionAttendue.QUELCONQUE, null, null, StatutLot.DONNE);

        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.DONNEE);
        Annonce nouvelle = annonce(marie, StatutAnnonce.PUBLIEE);
        assertThatThrownBy(() -> service.rattacher(10L, nouvelle.getId(), 1L))
                .isInstanceOf(RegleMetierException.class).hasMessageContaining("clos");
    }

    @Test
    void rouvrirLeLot_remetSesAnnoncesEnLigne() {
        Annonce annonce = annonce(marie, StatutAnnonce.PUBLIEE);
        lotDeMarie.rattacher(annonce);
        service.modifierPartiellement(10L, 1L, VersionAttendue.QUELCONQUE, null, null, StatutLot.RESERVE);

        service.modifierPartiellement(10L, 1L, VersionAttendue.QUELCONQUE, null, null, StatutLot.OUVERT);

        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.PUBLIEE);
    }

    @Test
    void transitionDeLotInterdite_exception() {
        assertThatThrownBy(() -> service.modifierPartiellement(10L, 1L, VersionAttendue.QUELCONQUE, null, null,
                StatutLot.DONNE)).isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void modifier_versionPerimee_412() {
        assertThatThrownBy(() -> service.modifier(10L, 1L, VersionAttendue.parmi(Set.of(3L)), "Nouveau titre", null))
                .isInstanceOf(VersionPerimeeException.class);
    }

    @Test
    void retirer_lesAnnoncesRedeviennentLibres_rienNEstSupprime() {
        Annonce annonce = annonce(marie, StatutAnnonce.PUBLIEE);
        lotDeMarie.rattacher(annonce);

        service.retirer(10L, 1L, VersionAttendue.parmi(Set.of(4L)));

        assertThat(lotDeMarie.getStatut()).isEqualTo(StatutLot.RETIRE);
        assertThat(annonce.getLot()).isNull();
        verify(depot, never()).delete(any());
    }

    @Test
    void lotRetire_invisiblePourLesAutres() {
        lotDeMarie.changerStatut(StatutLot.RETIRE, MAINTENANT);

        assertThatThrownBy(() -> service.consulter(10L, 2L))
                .isInstanceOf(fr.isima.web.dons.service.RessourceIntrouvableException.class);
        assertThat(service.consulter(10L, 1L)).isSameAs(lotDeMarie);
    }
}
