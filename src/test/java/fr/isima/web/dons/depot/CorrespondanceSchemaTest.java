package fr.isima.web.dons.depot;

import fr.isima.web.dons.config.ConfigurationJpa;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Avis;
import fr.isima.web.dons.domaine.BlocageId;
import fr.isima.web.dons.domaine.BlocageUtilisateur;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.FormatPhoto;
import fr.isima.web.dons.domaine.MotifSignalement;
import fr.isima.web.dons.domaine.Photo;
import fr.isima.web.dons.domaine.Signalement;
import fr.isima.web.dons.domaine.StatutSignalement;
import fr.isima.web.dons.domaine.Conversation;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.Favori;
import fr.isima.web.dons.domaine.FavoriId;
import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.domaine.Message;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.MotCle;
import fr.isima.web.dons.domaine.Notification;
import fr.isima.web.dons.domaine.RechercheSauvegardee;
import fr.isima.web.dons.domaine.Role;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.TypeNotification;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Le schéma provient exclusivement de Flyway ; Hibernate le valide au démarrage
 * ({@code ddl-auto: validate}, aussi exigé ici explicitement), ce qui échoue si une
 * entité ne correspond pas aux tables des migrations. Le test vérifie ensuite
 * l'aller-retour de chaque entité.
 */
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(ConfigurationJpa.class)
class CorrespondanceSchemaTest {

    @Autowired
    private TestEntityManager em;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void migrations_donneesDeReference_motsClesCharges() {
        Integer nombre = jdbc.queryForObject("select count(*) from mot_cle", Integer.class);
        assertThat(nombre).isGreaterThanOrEqualTo(30);
    }

    @Test
    void persistance_grapheComplet_allerRetour() {
        Utilisateur marie = em.persist(new Utilisateur("marie", " Marie@Exemple.FR ", "hash", "Marie"));
        Utilisateur lucie = em.persist(new Utilisateur("lucie", "lucie@exemple.fr", "hash", "Lucie"));
        MotCle tandem = em.persist(new MotCle("Tandem"));

        Lot lot = em.persist(new Lot(marie, "Lot de sport", null));
        Annonce annonce = new Annonce(marie, "Vélo de ville", "Cadre acier, freins à changer",
                Etat.A_REPARER, new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, em.find(Categorie.class, Categorie.ID_PAR_DEFAUT));
        annonce.ajouterMotCle(tandem);
        annonce.changerStatut(StatutAnnonce.PUBLIEE, Instant.parse("2026-11-20T09:12:00Z"));
        em.persist(annonce);
        lot.rattacher(annonce);

        em.persist(new Favori(lucie, annonce));

        CritereRecherche criteres = new CritereRecherche();
        criteres.setDepartement("63");
        criteres.setEtats(Set.of(Etat.A_REPARER, Etat.USAGE));
        criteres.setMotsCles(Set.of("Vélo"));
        RechercheSauvegardee recherche = em.persist(
                new RechercheSauvegardee(lucie, "Vélos 63", criteres, Instant.now()));

        Conversation conversation = em.persist(Conversation.surAnnonce(annonce, lucie));
        em.persist(new Message(conversation, lucie, "Toujours disponible ?"));
        em.persist(Notification.nouvelleAnnonce(recherche, annonce));
        em.persist(Notification.nouveauMessage(marie, conversation));
        em.flush();
        em.clear();

        Annonce relue = em.find(Annonce.class, annonce.getId());
        assertThat(relue.getVersion()).isNotNull();
        assertThat(relue.getDateModification()).isNotNull();
        assertThat(relue.getZone().getDepartement()).isEqualTo("63");
        assertThat(relue.getMotsCles()).extracting(MotCle::getLibelle).containsExactly("tandem");
        assertThat(relue.getLot().getId()).isEqualTo(lot.getId());
        assertThat(relue.getDonneur().getEmail()).isEqualTo("marie@exemple.fr");
        assertThat(relue.getDonneur().getRoles()).containsExactly(Role.UTILISATEUR);
        assertThat(relue.getDonneur().getZoneDefaut()).isNull();

        RechercheSauvegardee rechercheRelue = em.find(RechercheSauvegardee.class, recherche.getId());
        assertThat(rechercheRelue.getCriteres().getEtats()).containsExactly(Etat.USAGE, Etat.A_REPARER);
        assertThat(rechercheRelue.getCriteres().getMotsCles()).containsExactly("velo");
        assertThat(rechercheRelue.isNotificationsActivees()).isTrue();

        assertThat(em.find(Favori.class, new FavoriId(lucie.getId(), annonce.getId()))).isNotNull();
        Conversation conversationRelue = em.find(Conversation.class, conversation.getId());
        assertThat(conversationRelue.getDernierMessageLe()).isNotNull();
        assertThat(conversationRelue.aPourParticipant(marie.getId())).isTrue();

        List<TypeNotification> types = em.getEntityManager()
                .createQuery("select n.type from Notification n order by n.id", TypeNotification.class)
                .getResultList();
        assertThat(types).containsExactly(TypeNotification.NOUVELLE_ANNONCE_RECHERCHE,
                TypeNotification.NOUVEAU_MESSAGE);
        // V7 : clé d'unicité des notifications de message non lues, effacée à la lecture.
        assertThat(jdbc.queryForObject("select conversation_non_lue_id from notification where type = 'NOUVEAU_MESSAGE'",
                Long.class)).isEqualTo(conversation.getId());
        Notification message = em.getEntityManager().createQuery(
                "select n from Notification n where n.type = :type", Notification.class)
                .setParameter("type", TypeNotification.NOUVEAU_MESSAGE).getSingleResult();
        message.marquerLue();
        em.flush();
        assertThat(jdbc.queryForObject("select conversation_non_lue_id from notification where type = 'NOUVEAU_MESSAGE'",
                Long.class)).isNull();
    }

    /** Entités et colonnes de la migration V6 : écriture, relecture, associations. */
    @Test
    void persistance_modeleV6_allerRetour() {
        Utilisateur marie = em.persist(new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie"));
        Utilisateur lucie = em.persist(new Utilisateur("lucie", "lucie@exemple.fr", "hash", "Lucie"));
        Utilisateur paul = em.persist(new Utilisateur("paul", "paul@exemple.fr", "hash", "Paul"));
        Categorie loisirs = em.getEntityManager()
                .createQuery("select c from Categorie c where c.nom = 'Loisirs'", Categorie.class).getSingleResult();
        Categorie velos = em.persist(new Categorie("Vélos", "Vélos de toutes tailles", loisirs));

        Annonce annonce = new Annonce(marie, "Vélo de ville", "Cadre acier, freins à changer",
                Etat.A_REPARER, new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, velos);
        annonce.changerStatut(StatutAnnonce.PUBLIEE, Instant.parse("2026-11-20T09:12:00Z"));
        annonce.ajouterPhoto(FormatPhoto.PNG, 3, Photo.empreinteSha256(new byte[] {1, 2, 3}), Instant.now());
        annonce.reserverPour(lucie, Instant.now());
        annonce.changerStatut(StatutAnnonce.DONNEE, Instant.now());
        em.persist(annonce);

        Conversation conversation = em.persist(Conversation.surAnnonce(annonce, lucie));
        Message message = em.persist(new Message(conversation, lucie, "Merci encore !"));
        message.marquerLu(Instant.parse("2026-12-01T08:00:00Z"));
        em.persist(Avis.surDon(annonce, lucie, 5, "Donneuse ponctuelle"));
        em.persist(Signalement.surUtilisateur(paul, lucie, MotifSignalement.COMPORTEMENT_ABUSIF, null));
        Signalement surAnnonce = em.persist(Signalement.surAnnonce(paul, annonce, MotifSignalement.AUTRE, "Doublon"));
        surAnnonce.traiter(StatutSignalement.REJETE, marie, Instant.parse("2026-12-02T08:00:00Z"));
        em.persist(new BlocageUtilisateur(marie, paul));
        paul.suspendre();
        em.flush();
        em.clear();

        Annonce relue = em.find(Annonce.class, annonce.getId());
        assertThat(relue.getDateDon()).as("V7 : date du don").isNotNull();
        assertThat(relue.getCategorie().getNom()).isEqualTo("Vélos");
        assertThat(relue.getCategorie().getParent().getNom()).isEqualTo("Loisirs");
        assertThat(relue.getPhotos()).extracting(Photo::getEmpreinteSha256)
                .containsExactly("039058c6f2c0cb492c533b0a4d14ef77cc0f78abccced5287d84a1a2011cfb81");
        assertThat(em.find(Categorie.class, loisirs.getId()).getSousCategories()).extracting(Categorie::getNom)
                .contains("Vélos", "Sport et vélo");
        assertThat(em.find(Message.class, message.getId()).getDateLecture())
                .isEqualTo(Instant.parse("2026-12-01T08:00:00Z"));
        assertThat(em.find(Utilisateur.class, paul.getId()).isActif()).isFalse();

        Avis avis = em.getEntityManager().createQuery("select a from Avis a", Avis.class).getSingleResult();
        assertThat(avis.getDestinataire().getPseudo()).isEqualTo("marie");
        assertThat(avis.getAuteur().getPseudo()).isEqualTo("lucie");
        assertThat(avis.getNote()).isEqualTo(5);
        assertThat(avis.getDateCreation()).isNotNull();

        List<Signalement> signalements = em.getEntityManager()
                .createQuery("select s from Signalement s order by s.id", Signalement.class).getResultList();
        assertThat(signalements).extracting(Signalement::getStatut)
                .containsExactly(StatutSignalement.EN_ATTENTE, StatutSignalement.REJETE);
        assertThat(signalements.get(0).getUtilisateurSignale().getPseudo()).isEqualTo("lucie");
        assertThat(signalements.get(1).getAnnonce().getId()).isEqualTo(annonce.getId());
        assertThat(signalements.get(1).getAdministrateurTraitant().getPseudo()).isEqualTo("marie");
        assertThat(jdbc.queryForList("select en_attente from signalement order by id", Boolean.class))
                .containsExactly(true, null);

        BlocageUtilisateur blocage = em.find(BlocageUtilisateur.class, new BlocageId(marie.getId(), paul.getId()));
        assertThat(blocage.getDateBlocage()).isNotNull();
        assertThat(blocage.isNew()).isFalse();
    }

    @Test
    void instants_stockesEnUtc_independammentDuFuseauDeLaJvm() {
        Utilisateur marie = em.persist(new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie"));
        Instant publication = Instant.parse("2026-07-14T10:00:00Z");
        Annonce annonce = new Annonce(marie, "Table basse", "Table basse en chêne massif",
                Etat.BON_ETAT, new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, em.find(Categorie.class, Categorie.ID_PAR_DEFAUT));
        annonce.changerStatut(StatutAnnonce.PUBLIEE, publication);
        em.persistAndFlush(annonce);
        em.clear();

        LocalDateTime enBase = jdbc.queryForObject(
                "select date_publication from annonce where id = ?", LocalDateTime.class, annonce.getId());
        assertThat(enBase).isEqualTo(LocalDateTime.ofInstant(publication, ZoneOffset.UTC));
        assertThat(em.find(Annonce.class, annonce.getId()).getDatePublication()).isEqualTo(publication);
        assertThat(em.find(Annonce.class, annonce.getId()).getDateModification())
                .isCloseTo(Instant.now(), org.assertj.core.api.Assertions.within(1, ChronoUnit.MINUTES));
    }
}
