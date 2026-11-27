package fr.isima.web.dons.depot;

import fr.isima.web.dons.FabriqueDonnees;
import fr.isima.web.dons.config.ConfigurationJpa;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static fr.isima.web.dons.depot.SpecificationsAnnonce.aPourDonneur;
import static fr.isima.web.dons.depot.SpecificationsAnnonce.aPourId;
import static fr.isima.web.dons.depot.SpecificationsAnnonce.correspondA;
import static fr.isima.web.dons.depot.SpecificationsAnnonce.criteres;
import static fr.isima.web.dons.depot.SpecificationsAnnonce.publieesApres;
import static org.assertj.core.api.Assertions.assertThat;

/** Un test par critère, une combinaison, et la conjonction des mots-clés. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({ConfigurationJpa.class, FabriqueDonnees.class})
class SpecificationsAnnonceTest {

    private static final String VELO_VILLE = "Vélo de ville";
    private static final String VELO_ENFANT = "Vélo enfant";
    private static final String TABLE = "Table basse";
    private static final String TENTE = "Tente de camping";
    private static final String BROUILLON = "Vélo en brouillon";
    private static final String RETIREE = "Vélo retiré";
    private static final String DONNEE = "Canapé donné";

    @Autowired
    private DepotAnnonce depot;

    @Autowired
    private FabriqueDonnees fabrique;

    private Utilisateur marie;
    private Annonce veloVille;
    private Annonce brouillon;

    @BeforeEach
    void preparer() {
        marie = fabrique.utilisateur("marie");
        Utilisateur paul = fabrique.utilisateur("paul");
        Lot lot = fabrique.lot(paul, "Lot salon");

        veloVille = fabrique.annonce(marie).titre(VELO_VILLE).description("Cadre acier, freins à changer")
                .etat(Etat.A_REPARER).zone("63000", "Clermont-Ferrand").modeRemise(ModeRemise.MAIN_PROPRE)
                .motsCles("velo", "sport").publieeLe(Instant.parse("2026-11-20T09:00:00Z")).enregistrer();
        fabrique.annonce(paul).titre(VELO_ENFANT).description("Petites roues fournies")
                .etat(Etat.BON_ETAT).zone("69003", "Lyon").modeRemise(ModeRemise.ENVOI)
                .motsCles("velo", "enfant").publieeLe(Instant.parse("2026-11-21T09:00:00Z")).enregistrer();
        fabrique.annonce(paul).titre(TABLE).description("Chêne massif, 100% bois")
                .etat(Etat.BON_ETAT).zone("63200", "Riom").modeRemise(ModeRemise.MAIN_PROPRE_OU_ENVOI)
                .motsCles("meuble").lot(lot).publieeLe(Instant.parse("2026-11-22T09:00:00Z")).enregistrer();
        fabrique.annonce(marie).titre(TENTE).description("Tente quatre places")
                .etat(Etat.USAGE).zone("63000", "Clermont-Ferrand").modeRemise(ModeRemise.MAIN_PROPRE)
                .motsCles("camping", "sport").statut(StatutAnnonce.RESERVEE)
                .publieeLe(Instant.parse("2026-11-23T09:00:00Z")).enregistrer();
        brouillon = fabrique.annonce(marie).titre(BROUILLON).motsCles("velo")
                .statut(StatutAnnonce.BROUILLON).enregistrer();
        fabrique.annonce(marie).titre(RETIREE).motsCles("velo").statut(StatutAnnonce.RETIREE).enregistrer();
        fabrique.annonce(paul).titre(DONNEE).motsCles("meuble").statut(StatutAnnonce.DONNEE).enregistrer();
        fabrique.synchroniser();
    }

    private List<String> titres(Specification<Annonce> specification) {
        return depot.findAll(specification, Sort.by("titre")).stream().map(Annonce::getTitre).toList();
    }

    private static CritereRecherche critere() {
        return new CritereRecherche();
    }

    @Test
    void sansCritere_seulesPublieesEtReservees() {
        assertThat(titres(correspondA(critere()))).containsExactlyInAnyOrder(VELO_VILLE, VELO_ENFANT, TABLE, TENTE);
    }

    @Test
    void texte_dansLeTitre_insensibleALaCasse() {
        CritereRecherche c = critere();
        c.setTexte("VÉLO");
        assertThat(titres(correspondA(c))).containsExactlyInAnyOrder(VELO_VILLE, VELO_ENFANT);
    }

    @Test
    void texte_dansLaDescription() {
        CritereRecherche c = critere();
        c.setTexte("chêne");
        assertThat(titres(correspondA(c))).containsExactly(TABLE);
    }

    @Test
    void texte_jokersLikeEchappes_prisLitteralement() {
        CritereRecherche pourcent = critere();
        pourcent.setTexte("%");
        assertThat(titres(correspondA(pourcent))).containsExactly(TABLE);

        CritereRecherche souligne = critere();
        souligne.setTexte("_");
        assertThat(titres(correspondA(souligne))).isEmpty();
    }

    @Test
    void codePostal_egalite() {
        CritereRecherche c = critere();
        c.setCodePostal("63000");
        assertThat(titres(correspondA(c))).containsExactlyInAnyOrder(VELO_VILLE, TENTE);
    }

    @Test
    void departement_egalite() {
        CritereRecherche c = critere();
        c.setDepartement("63");
        assertThat(titres(correspondA(c))).containsExactlyInAnyOrder(VELO_VILLE, TABLE, TENTE);
    }

    @Test
    void etats_appartenance() {
        CritereRecherche unEtat = critere();
        unEtat.setEtats(Set.of(Etat.BON_ETAT));
        assertThat(titres(correspondA(unEtat))).containsExactlyInAnyOrder(VELO_ENFANT, TABLE);

        CritereRecherche deuxEtats = critere();
        deuxEtats.setEtats(Set.of(Etat.BON_ETAT, Etat.USAGE));
        assertThat(titres(correspondA(deuxEtats))).containsExactlyInAnyOrder(VELO_ENFANT, TABLE, TENTE);
    }

    @Test
    void modeRemise_inclutMainPropreOuEnvoi() {
        CritereRecherche mainPropre = critere();
        mainPropre.setModeRemise(ModeRemise.MAIN_PROPRE);
        assertThat(titres(correspondA(mainPropre))).containsExactlyInAnyOrder(VELO_VILLE, TABLE, TENTE);

        CritereRecherche envoi = critere();
        envoi.setModeRemise(ModeRemise.ENVOI);
        assertThat(titres(correspondA(envoi))).containsExactlyInAnyOrder(VELO_ENFANT, TABLE);
    }

    @Test
    void motsCles_unSeul() {
        CritereRecherche c = critere();
        c.setMotsCles(List.of("velo"));
        assertThat(titres(correspondA(c))).containsExactlyInAnyOrder(VELO_VILLE, VELO_ENFANT);
    }

    @Test
    void motsCles_deux_conjonctionEtPasDisjonction() {
        CritereRecherche c = critere();
        c.setMotsCles(List.of("velo", "sport"));
        assertThat(titres(correspondA(c))).containsExactly(VELO_VILLE);

        CritereRecherche incompatibles = critere();
        incompatibles.setMotsCles(List.of("velo", "meuble"));
        assertThat(titres(correspondA(incompatibles))).isEmpty();
    }

    @Test
    void motsCles_libellesBruts_normalisesAvantFiltrage() {
        CritereRecherche c = critere();
        c.setMotsCles(List.of(" Vélo ", "SPORT"));
        assertThat(titres(correspondA(c))).containsExactly(VELO_VILLE);
    }

    @Test
    void uniquementEnLot_vraiOuFaux() {
        CritereRecherche enLot = critere();
        enLot.setUniquementEnLot(true);
        assertThat(titres(correspondA(enLot))).containsExactly(TABLE);

        CritereRecherche horsLot = critere();
        horsLot.setUniquementEnLot(false);
        assertThat(titres(correspondA(horsLot))).containsExactlyInAnyOrder(VELO_VILLE, VELO_ENFANT, TENTE);
    }

    @Test
    void combinaison_departementEtatEtMotCle() {
        CritereRecherche c = critere();
        c.setDepartement("63");
        c.setEtats(Set.of(Etat.A_REPARER, Etat.USAGE));
        c.setMotsCles(List.of("sport"));
        assertThat(titres(correspondA(c))).containsExactlyInAnyOrder(VELO_VILLE, TENTE);

        c.setModeRemise(ModeRemise.MAIN_PROPRE);
        c.setTexte("cadre");
        assertThat(titres(correspondA(c))).containsExactly(VELO_VILLE);
    }

    @Test
    void moteurDeNotification_memeSpecificationRestreinteAUneAnnonce() {
        CritereRecherche c = critere();
        c.setMotsCles(List.of("velo"));

        assertThat(depot.exists(correspondA(c).and(aPourId(veloVille.getId())))).isTrue();
        assertThat(depot.exists(correspondA(c).and(aPourId(brouillon.getId())))).isFalse();
    }

    @Test
    void criteresSansVisibilite_mesAnnonces_incluentBrouillonsEtRetirees() {
        CritereRecherche c = critere();
        c.setMotsCles(List.of("velo"));
        assertThat(titres(criteres(c).and(aPourDonneur(marie.getId()))))
                .containsExactlyInAnyOrder(VELO_VILLE, BROUILLON, RETIREE);
    }

    @Test
    void publieesApres_bornesStrictes() {
        assertThat(titres(correspondA(critere()).and(publieesApres(Instant.parse("2026-11-21T09:00:00Z")))))
                .containsExactlyInAnyOrder(TABLE, TENTE);
    }

    @Test
    void pagination_motsClesSansDoublonNiPaginationEnMemoire() {
        CritereRecherche c = critere();
        c.setMotsCles(List.of("sport"));
        Page<Annonce> page = depot.findAll(correspondA(c),
                PageRequest.of(0, 1, Sort.by(Sort.Direction.DESC, "datePublication")));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(Annonce::getTitre).containsExactly(TENTE);
        assertThat(page.getContent().getFirst().getMotsCles()).hasSize(2);
    }
}
