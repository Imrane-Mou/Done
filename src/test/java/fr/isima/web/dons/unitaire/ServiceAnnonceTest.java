package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.depot.DepotAnnonce;
import fr.isima.web.dons.depot.DepotCategorie;
import fr.isima.web.dons.depot.DepotMotCle;
import fr.isima.web.dons.depot.DepotPhoto;
import fr.isima.web.dons.depot.DepotUtilisateur;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.ContenuPhoto;
import fr.isima.web.dons.domaine.FormatPhoto;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.MotCle;
import fr.isima.web.dons.domaine.Photo;
import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.TransitionInterditeException;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import fr.isima.web.dons.service.AccesRefuseException;
import fr.isima.web.dons.service.DonneesAnnonce;
import fr.isima.web.dons.service.PhotoInvalideException;
import fr.isima.web.dons.service.PhotoTropVolumineuseException;
import fr.isima.web.dons.service.RessourceIntrouvableException;
import fr.isima.web.dons.service.ServiceAnnonce;
import fr.isima.web.dons.service.VersionAttendue;
import fr.isima.web.dons.service.VersionPerimeeException;
import fr.isima.web.dons.service.evenement.AnnoncePubliee;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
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
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ServiceAnnonceTest {

    private static final Instant MAINTENANT = Instant.parse("2026-11-27T10:00:00Z");
    private static final long ID_ANNONCE = 42L;

    @Mock
    private DepotAnnonce depot;
    @Mock
    private DepotMotCle depotMotCle;
    @Mock
    private DepotUtilisateur depotUtilisateur;
    @Mock
    private DepotPhoto depotPhoto;
    @Mock
    private DepotCategorie depotCategorie;
    @Mock
    private ApplicationEventPublisher evenements;

    private ServiceAnnonce service;
    private Utilisateur marie;
    private Utilisateur paul;

    @BeforeEach
    void preparer() {
        service = new ServiceAnnonce(depot, depotMotCle, depotUtilisateur, depotPhoto, depotCategorie, evenements,
                Clock.fixed(MAINTENANT, ZoneOffset.UTC));
        marie = avecId(new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie"), 1L);
        paul = avecId(new Utilisateur("paul", "paul@exemple.fr", "hash", "Paul"), 2L);
        lenient().when(depot.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(depotMotCle.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(depotMotCle.findByLibelleIn(anyCollection())).thenReturn(List.of());
        lenient().when(depotUtilisateur.findById(1L)).thenReturn(Optional.of(marie));
        lenient().when(depotCategorie.findById(Categorie.ID_PAR_DEFAUT))
                .thenReturn(Optional.of(avecId(new Categorie("Divers", null, null), Categorie.ID_PAR_DEFAUT)));
    }

    private static <T> T avecId(T entite, Long id) {
        ReflectionTestUtils.setField(entite, "id", id);
        return entite;
    }

    private static DonneesAnnonce donnees(StatutAnnonce statut, Set<String> motsCles) {
        return new DonneesAnnonce("Vélo de ville", "Cadre acier, freins à changer", Etat.A_REPARER,
                "63000", "Clermont-Ferrand", ModeRemise.MAIN_PROPRE, motsCles, statut);
    }

    private Annonce annonceDeMarie(StatutAnnonce statut) {
        Annonce annonce = avecId(new Annonce(marie, "Table basse", "Table basse en chêne massif",
                Etat.BON_ETAT, new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, new Categorie("Divers", null, null)), ID_ANNONCE);
        ReflectionTestUtils.setField(annonce, "version", 3L);
        if (statut != StatutAnnonce.BROUILLON) {
            annonce.changerStatut(StatutAnnonce.PUBLIEE, MAINTENANT.minusSeconds(3600));
            annonce.changerStatut(statut, MAINTENANT.minusSeconds(3600));
        }
        when(depot.findAvecDetailsById(ID_ANNONCE)).thenReturn(Optional.of(annonce));
        return annonce;
    }

    @Test
    void creer_sansStatut_brouillonSansDatePublication() {
        Annonce annonce = service.creer(1L, donnees(null, Set.of()));

        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.BROUILLON);
        assertThat(annonce.getDatePublication()).isNull();
        assertThat(annonce.getDonneur()).isEqualTo(marie);
        assertThat(annonce.getZone().getDepartement()).isEqualTo("63");
    }

    @Test
    void creer_publiee_datePublicationDonneeParLHorloge() {
        Annonce annonce = service.creer(1L, donnees(StatutAnnonce.PUBLIEE, Set.of()));

        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.PUBLIEE);
        assertThat(annonce.getDatePublication()).isEqualTo(MAINTENANT);
    }

    @Test
    void creer_statutInitialHorsCycle_transitionInterdite() {
        assertThatThrownBy(() -> service.creer(1L, donnees(StatutAnnonce.RESERVEE, Set.of())))
                .isInstanceOf(TransitionInterditeException.class);
        verify(depot, never()).saveAndFlush(any());
    }

    @Test
    void creer_motsClesBruts_normalisesEtCreesSiInconnus() {
        when(depotMotCle.findByLibelleIn(anyCollection())).thenReturn(List.of(new MotCle("velo")));

        Annonce annonce = service.creer(1L, donnees(null, Set.of("Vélo", " Sport ! ")));

        assertThat(annonce.getMotsCles()).extracting(MotCle::getLibelle).containsExactlyInAnyOrder("velo", "sport");
        verify(depotMotCle).save(any(MotCle.class));
    }

    @Test
    void consulter_brouillonDAutrui_introuvable() {
        annonceDeMarie(StatutAnnonce.BROUILLON);

        assertThatThrownBy(() -> service.consulter(ID_ANNONCE, paul.getId()))
                .isInstanceOf(RessourceIntrouvableException.class);
        assertThatThrownBy(() -> service.consulter(ID_ANNONCE, null))
                .isInstanceOf(RessourceIntrouvableException.class);
        assertThat(service.consulter(ID_ANNONCE, marie.getId())).isNotNull();
    }

    @Test
    void consulter_annoncePublieeAnonyme_visible() {
        annonceDeMarie(StatutAnnonce.PUBLIEE);
        assertThat(service.consulter(ID_ANNONCE, null).getTitre()).isEqualTo("Table basse");
    }

    @Test
    void consulter_annonceRetireeDAutrui_introuvable() {
        annonceDeMarie(StatutAnnonce.RETIREE);
        assertThatThrownBy(() -> service.consulter(ID_ANNONCE, paul.getId()))
                .isInstanceOf(RessourceIntrouvableException.class);
    }

    @Test
    void remplacer_nonProprietaire_accesRefuseSansEcriture() {
        annonceDeMarie(StatutAnnonce.PUBLIEE);

        assertThatThrownBy(() -> service.remplacer(ID_ANNONCE, paul.getId(), VersionAttendue.QUELCONQUE, donnees(null, Set.of())))
                .isInstanceOf(AccesRefuseException.class);
        verify(depot, never()).saveAndFlush(any());
    }

    @Test
    void remplacer_proprietaire_contenuRemplaceStatutConserve() {
        annonceDeMarie(StatutAnnonce.PUBLIEE);

        Annonce annonce = service.remplacer(ID_ANNONCE, marie.getId(), VersionAttendue.QUELCONQUE, donnees(null, Set.of("velo")));

        assertThat(annonce.getTitre()).isEqualTo("Vélo de ville");
        assertThat(annonce.getEtat()).isEqualTo(Etat.A_REPARER);
        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.PUBLIEE);
    }

    @Test
    void modifierPartiellement_transitionAutorisee_appliquee() {
        annonceDeMarie(StatutAnnonce.PUBLIEE);

        Annonce annonce = service.modifierPartiellement(ID_ANNONCE, marie.getId(), VersionAttendue.QUELCONQUE,
                new DonneesAnnonce(null, null, null, null, null, null, null, StatutAnnonce.RESERVEE));

        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.RESERVEE);
    }

    @Test
    void modifierPartiellement_transitionInterdite_exception() {
        annonceDeMarie(StatutAnnonce.PUBLIEE);

        assertThatThrownBy(() -> service.modifierPartiellement(ID_ANNONCE, marie.getId(), VersionAttendue.QUELCONQUE,
                new DonneesAnnonce(null, null, null, null, null, null, null, StatutAnnonce.BROUILLON)))
                .isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void modifierPartiellement_champsAbsents_inchanges() {
        annonceDeMarie(StatutAnnonce.PUBLIEE);

        Annonce annonce = service.modifierPartiellement(ID_ANNONCE, marie.getId(), VersionAttendue.QUELCONQUE,
                new DonneesAnnonce("Nouveau titre", null, null, "63200", null, null, null, null));

        assertThat(annonce.getTitre()).isEqualTo("Nouveau titre");
        assertThat(annonce.getDescription()).isEqualTo("Table basse en chêne massif");
        assertThat(annonce.getEtat()).isEqualTo(Etat.BON_ETAT);
        assertThat(annonce.getZone().getCodePostal()).isEqualTo("63200");
        assertThat(annonce.getZone().getVille()).isEqualTo("Clermont-Ferrand");
    }

    @Test
    void retirer_proprietaire_statutRetiree() {
        annonceDeMarie(StatutAnnonce.RESERVEE);
        assertThat(service.retirer(ID_ANNONCE, marie.getId(), VersionAttendue.QUELCONQUE).getStatut()).isEqualTo(StatutAnnonce.RETIREE);
    }

    @Test
    void retirer_nonProprietaire_accesRefuse() {
        annonceDeMarie(StatutAnnonce.PUBLIEE);
        assertThatThrownBy(() -> service.retirer(ID_ANNONCE, paul.getId(), VersionAttendue.QUELCONQUE)).isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void ajouterMotCle_dejaPresent_idempotent() {
        Annonce annonce = annonceDeMarie(StatutAnnonce.PUBLIEE);
        MotCle velo = new MotCle("velo");
        annonce.ajouterMotCle(velo);
        when(depotMotCle.findByLibelleIn(anyCollection())).thenReturn(List.of(velo));

        service.ajouterMotCle(ID_ANNONCE, marie.getId(), "Vélo");

        assertThat(annonce.getMotsCles()).hasSize(1);
        verify(depotMotCle, never()).save(any());
    }

    @Test
    void remplacer_versionPerimee_412SansEcriture() {
        annonceDeMarie(StatutAnnonce.PUBLIEE);

        assertThatThrownBy(() -> service.remplacer(ID_ANNONCE, marie.getId(),
                VersionAttendue.parmi(Set.of(2L)), donnees(null, Set.of())))
                .isInstanceOf(VersionPerimeeException.class);
        verify(depot, never()).saveAndFlush(any());
    }

    @Test
    void remplacer_versionCourante_acceptee() {
        annonceDeMarie(StatutAnnonce.PUBLIEE);
        assertThat(service.remplacer(ID_ANNONCE, marie.getId(), VersionAttendue.parmi(Set.of(3L)),
                donnees(null, Set.of())).getTitre()).isEqualTo("Vélo de ville");
    }

    @Test
    void remplacer_nonProprietaireAvecVersionPerimee_403AvantLe412() {
        annonceDeMarie(StatutAnnonce.PUBLIEE);
        assertThatThrownBy(() -> service.remplacer(ID_ANNONCE, paul.getId(),
                VersionAttendue.parmi(Set.of(2L)), donnees(null, Set.of())))
                .isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void creer_publiee_evenementDePublication() {
        when(depot.saveAndFlush(any())).thenAnswer(i -> avecId(i.getArgument(0), 99L));

        service.creer(1L, donnees(StatutAnnonce.PUBLIEE, Set.of()));

        verify(evenements).publishEvent(new AnnoncePubliee(99L, 1L));
    }

    @Test
    void creer_brouillon_aucunEvenement() {
        service.creer(1L, donnees(null, Set.of()));
        verify(evenements, never()).publishEvent(any());
    }

    @Test
    void publierUnBrouillon_evenement_puisRepublication_aucunNouvelEvenement() {
        annonceDeMarie(StatutAnnonce.BROUILLON);
        DonneesAnnonce publier = new DonneesAnnonce(null, null, null, null, null, null, null, StatutAnnonce.PUBLIEE);
        DonneesAnnonce reserver = new DonneesAnnonce(null, null, null, null, null, null, null, StatutAnnonce.RESERVEE);

        service.modifierPartiellement(ID_ANNONCE, marie.getId(), VersionAttendue.QUELCONQUE, publier);
        service.modifierPartiellement(ID_ANNONCE, marie.getId(), VersionAttendue.QUELCONQUE, reserver);
        service.modifierPartiellement(ID_ANNONCE, marie.getId(), VersionAttendue.QUELCONQUE, publier);

        verify(evenements, org.mockito.Mockito.times(1)).publishEvent(any(AnnoncePubliee.class));
    }

    // ------------------------------------------------------------------ photos

    /** Plus petit contenu portant la signature JPEG. */
    private static final byte[] JPEG = imageJpeg(0);

    /** Vraie image JPEG de 2 × 2 pixels ; deux couleurs donnent deux contenus distincts. */
    static byte[] imageJpeg(int couleur) {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(2, 2,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, couleur);
        java.io.ByteArrayOutputStream sortie = new java.io.ByteArrayOutputStream();
        try {
            javax.imageio.ImageIO.write(image, "jpg", sortie);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return sortie.toByteArray();
    }

    /** Annonce de marie dont le {@code flush} attribue un identifiant aux nouvelles photos, comme la base. */
    private Annonce annonceDeMarieAvecPhotos() {
        Annonce annonce = annonceDeMarie(StatutAnnonce.PUBLIEE);
        long[] suivant = {100L};
        lenient().doAnswer(i -> {
            annonce.getPhotos().stream().filter(p -> p.getId() == null).forEach(p -> avecId(p, suivant[0]++));
            return null;
        }).when(depot).flush();
        return annonce;
    }

    @Test
    void ajouterPhoto_donneur_formatReconnuEtOctetsEnregistres() {
        Annonce annonce = annonceDeMarieAvecPhotos();

        Photo photo = service.ajouterPhoto(ID_ANNONCE, marie.getId(), VersionAttendue.QUELCONQUE, JPEG);

        assertThat(photo.getFormat()).isEqualTo(FormatPhoto.JPEG);
        assertThat(photo.getTaille()).isEqualTo(JPEG.length);
        assertThat(photo.getDateAjout()).isEqualTo(MAINTENANT);
        assertThat(annonce.getPhotos()).containsExactly(photo);
        verify(depot).flush();
        verify(depotPhoto).save(org.mockito.ArgumentMatchers.argThat((ContenuPhoto c) -> c.getId().equals(photo.getId())
                && c.isNew() && java.util.Arrays.equals(c.getOctets(), JPEG)));
    }

    @Test
    void ajouterPhoto_nonDonneur_accesRefuseSansEcriture() {
        annonceDeMarie(StatutAnnonce.PUBLIEE);

        assertThatThrownBy(() -> service.ajouterPhoto(ID_ANNONCE, paul.getId(), VersionAttendue.QUELCONQUE, JPEG))
                .isInstanceOf(AccesRefuseException.class);
        verify(depotPhoto, never()).save(any());
    }

    @Test
    void ajouterPhoto_versionPerimee_refusee() {
        annonceDeMarie(StatutAnnonce.PUBLIEE);

        assertThatThrownBy(() -> service.ajouterPhoto(ID_ANNONCE, marie.getId(), VersionAttendue.parmi(Set.of(1L)), JPEG))
                .isInstanceOf(VersionPerimeeException.class);
    }

    @Test
    void ajouterPhoto_contenuQuiNEstPasUneImage_refuse() {
        annonceDeMarie(StatutAnnonce.PUBLIEE);
        byte[] texte = "<script>alert(1)</script>".getBytes(java.nio.charset.StandardCharsets.UTF_8);

        assertThatThrownBy(() -> service.ajouterPhoto(ID_ANNONCE, marie.getId(), VersionAttendue.QUELCONQUE, texte))
                .isInstanceOf(PhotoInvalideException.class);
        verify(depotPhoto, never()).save(any());
    }

    @Test
    void ajouterPhoto_auDelaDeLaTailleMaximale_refusee() {
        annonceDeMarie(StatutAnnonce.PUBLIEE);
        byte[] grosse = java.util.Arrays.copyOf(JPEG, Photo.TAILLE_MAX + 1);

        assertThatThrownBy(() -> service.ajouterPhoto(ID_ANNONCE, marie.getId(), VersionAttendue.QUELCONQUE, grosse))
                .isInstanceOf(PhotoTropVolumineuseException.class);
    }

    @Test
    void ajouterPhoto_auDelaDuMaximum_regleMetier() {
        annonceDeMarieAvecPhotos();
        for (int i = 0; i < Annonce.MAX_PHOTOS; i++) {
            service.ajouterPhoto(ID_ANNONCE, marie.getId(), VersionAttendue.QUELCONQUE, imageJpeg(0x111111 * (i + 1)));
        }

        assertThatThrownBy(() -> service.ajouterPhoto(ID_ANNONCE, marie.getId(), VersionAttendue.QUELCONQUE, JPEG))
                .isInstanceOf(RegleMetierException.class)
                .hasMessageContaining(String.valueOf(Annonce.MAX_PHOTOS));
    }

    @Test
    void retirerPhoto_inconnue_idempotent() {
        Annonce annonce = annonceDeMarie(StatutAnnonce.PUBLIEE);
        Photo photo = avecId(annonce.ajouterPhoto(FormatPhoto.PNG, 10, "e".repeat(64), MAINTENANT), 7L);

        service.retirerPhoto(ID_ANNONCE, marie.getId(), 999L);
        assertThat(annonce.getPhotos()).containsExactly(photo);

        service.retirerPhoto(ID_ANNONCE, marie.getId(), 7L);
        service.retirerPhoto(ID_ANNONCE, marie.getId(), 7L);
        assertThat(annonce.getPhotos()).isEmpty();
    }
}
