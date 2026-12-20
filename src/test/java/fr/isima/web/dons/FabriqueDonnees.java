package fr.isima.web.dons;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.MotCle;
import fr.isima.web.dons.domaine.RechercheSauvegardee;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import jakarta.persistence.EntityManager;
import org.springframework.boot.test.context.TestConfiguration;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Jeux de données des tests (patron <i>builder</i>). Chaque test construit
 * exactement les données dont il a besoin ; le profil {@code test} ne charge
 * aucune donnée de démonstration.
 * <p>
 * À importer avec {@code @Import(FabriqueDonnees.class)}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class FabriqueDonnees {

    /** Mot de passe de tous les comptes créés par la fabrique. */
    public static final String MOT_DE_PASSE = "motdepasse";

    /** Empreinte BCrypt (coût 12) de {@link #MOT_DE_PASSE}. */
    public static final String EMPREINTE_MOT_DE_PASSE =
            "$2a$12$xK/6dfjE.9XLeR0cVzX1B..O262sUqLl0dJtzvS4T6JcPBN0HaHw.";

    private final EntityManager em;

    public FabriqueDonnees(EntityManager em) {
        this.em = em;
    }

    public Utilisateur utilisateur(String pseudo) {
        Utilisateur utilisateur = new Utilisateur(pseudo, pseudo + "@exemple.fr",
                EMPREINTE_MOT_DE_PASSE, "Compte " + pseudo);
        em.persist(utilisateur);
        return utilisateur;
    }

    /** Mot-clé existant (données de référence) ou créé à la volée. */
    public MotCle motCle(String libelle) {
        String normalise = MotCle.normaliser(libelle);
        return em.createQuery("select m from MotCle m where m.libelle = :libelle", MotCle.class)
                .setParameter("libelle", normalise)
                .getResultStream()
                .findFirst()
                .orElseGet(() -> {
                    MotCle motCle = new MotCle(normalise);
                    em.persist(motCle);
                    return motCle;
                });
    }

    public ConstructeurAnnonce annonce(Utilisateur donneur) {
        return new ConstructeurAnnonce(donneur);
    }

    public Lot lot(Utilisateur donneur, String titre) {
        Lot lot = new Lot(donneur, titre, null);
        em.persist(lot);
        return lot;
    }

    /** « Divers » (identifiant 1), créée par la migration V6. */
    public Categorie categorieParDefaut() {
        return em.find(Categorie.class, Categorie.ID_PAR_DEFAUT);
    }

    /** Catégorie créée par la migration V6, désignée par son nom. */
    public Categorie categorie(String nom) {
        return em.createQuery("select c from Categorie c where c.nom = :nom", Categorie.class)
                .setParameter("nom", nom).getSingleResult();
    }

    /** Nouvelle catégorie (racine si {@code parent} est {@code null}). */
    public Categorie nouvelleCategorie(String nom, Categorie parent) {
        Categorie categorie = new Categorie(nom, null, parent);
        em.persist(categorie);
        return categorie;
    }

    public RechercheSauvegardee recherche(Utilisateur proprietaire, String nom, CritereRecherche criteres) {
        RechercheSauvegardee recherche = new RechercheSauvegardee(proprietaire, nom, criteres, Instant.now());
        em.persist(recherche);
        return recherche;
    }

    public void synchroniser() {
        em.flush();
        em.clear();
    }

    /** Référence gérée par la session courante (comme {@code getReferenceById} dans un service). */
    public <T> T reference(Class<T> type, Long id) {
        return em.getReference(type, id);
    }

    /** Construction fluide d'une annonce, publiée par défaut. */
    public final class ConstructeurAnnonce {

        private final Utilisateur donneur;
        private String titre = "Objet à donner";
        private String description = "Description de l'objet à donner";
        private Etat etat = Etat.BON_ETAT;
        private Zone zone = new Zone("63000", "Clermont-Ferrand");
        private ModeRemise modeRemise = ModeRemise.MAIN_PROPRE;
        private StatutAnnonce statut = StatutAnnonce.PUBLIEE;
        private Instant datePublication = Instant.parse("2026-11-20T09:00:00Z");
        private final List<String> motsCles = new ArrayList<>();
        private Lot lot;
        private Categorie categorie;

        private ConstructeurAnnonce(Utilisateur donneur) {
            this.donneur = donneur;
        }

        public ConstructeurAnnonce titre(String titre) {
            this.titre = titre;
            return this;
        }

        public ConstructeurAnnonce description(String description) {
            this.description = description;
            return this;
        }

        public ConstructeurAnnonce etat(Etat etat) {
            this.etat = etat;
            return this;
        }

        public ConstructeurAnnonce zone(String codePostal, String ville) {
            this.zone = new Zone(codePostal, ville);
            return this;
        }

        public ConstructeurAnnonce modeRemise(ModeRemise modeRemise) {
            this.modeRemise = modeRemise;
            return this;
        }

        public ConstructeurAnnonce statut(StatutAnnonce statut) {
            this.statut = statut;
            return this;
        }

        public ConstructeurAnnonce publieeLe(Instant datePublication) {
            this.datePublication = datePublication;
            return this;
        }

        public ConstructeurAnnonce motsCles(String... libelles) {
            this.motsCles.addAll(List.of(libelles));
            return this;
        }

        public ConstructeurAnnonce lot(Lot lot) {
            this.lot = lot;
            return this;
        }

        public ConstructeurAnnonce categorie(Categorie categorie) {
            this.categorie = categorie;
            return this;
        }

        public Annonce enregistrer() {
            if (categorie == null) {
                categorie = categorieParDefaut();
            }
            Annonce annonce = new Annonce(donneur, titre, description, etat, zone, modeRemise, categorie);
            motsCles.forEach(m -> annonce.ajouterMotCle(motCle(m)));
            appliquerStatut(annonce);
            em.persist(annonce);
            if (lot != null) {
                lot.rattacher(annonce);
            }
            return annonce;
        }

        private void appliquerStatut(Annonce annonce) {
            switch (statut) {
                case BROUILLON -> { }
                case PUBLIEE -> annonce.changerStatut(StatutAnnonce.PUBLIEE, datePublication);
                case RESERVEE -> {
                    annonce.changerStatut(StatutAnnonce.PUBLIEE, datePublication);
                    annonce.changerStatut(StatutAnnonce.RESERVEE, datePublication);
                }
                case DONNEE -> {
                    annonce.changerStatut(StatutAnnonce.PUBLIEE, datePublication);
                    annonce.changerStatut(StatutAnnonce.RESERVEE, datePublication);
                    annonce.changerStatut(StatutAnnonce.DONNEE, datePublication);
                }
                case RETIREE -> {
                    annonce.changerStatut(StatutAnnonce.PUBLIEE, datePublication);
                    annonce.changerStatut(StatutAnnonce.RETIREE, datePublication);
                }
            }
        }
    }
}
