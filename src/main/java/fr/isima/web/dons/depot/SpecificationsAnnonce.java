package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.MotCle;
import fr.isima.web.dons.domaine.StatutAnnonce;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * <b>Unique implémentation du filtrage des annonces.</b>
 * <p>
 * {@link #correspondA(CritereRecherche)} est utilisée à l'identique par la
 * recherche interactive ({@code GET /annonces}), par l'exécution d'une recherche
 * sauvegardée et par le moteur de notification : une recherche sauvegardée ne
 * peut donc pas notifier autre chose que ce qu'elle afficherait.
 */
public final class SpecificationsAnnonce {

    private static final char ECHAPPEMENT = '\\';

    private SpecificationsAnnonce() {
    }

    /** Critères de recherche <b>et</b> visibilité publique (PUBLIEE, RESERVEE). */
    public static Specification<Annonce> correspondA(CritereRecherche criteres) {
        return criteres(criteres).and(visiblesPubliquement());
    }

    /** Critères de recherche seuls, sans condition de statut (ex. : « mes annonces »). */
    public static Specification<Annonce> criteres(CritereRecherche c) {
        return (racine, requete, cb) -> {
            List<Predicate> predicats = new ArrayList<>();
            if (c.getTexte() != null) {
                predicats.add(contientTexte(racine, cb, c.getTexte()));
            }
            if (c.getCodePostal() != null) {
                predicats.add(cb.equal(racine.get("zone").get("codePostal"), c.getCodePostal()));
            }
            if (c.getDepartement() != null) {
                predicats.add(cb.equal(racine.get("zone").get("departement"), c.getDepartement()));
            }
            if (!c.getEtats().isEmpty()) {
                predicats.add(racine.get("etat").in(c.getEtats()));
            }
            if (c.getModeRemise() != null) {
                predicats.add(racine.get("modeRemise").in(modesCompatibles(c.getModeRemise())));
            }
            if (!c.getMotsCles().isEmpty()) {
                predicats.add(porteTousLesMotsCles(racine, requete, cb, c.getMotsCles()));
            }
            if (c.getUniquementEnLot() != null) {
                Path<Object> lot = racine.get("lot");
                predicats.add(c.getUniquementEnLot() ? cb.isNotNull(lot) : cb.isNull(lot));
            }
            if (c.getCategorie() != null) {
                // La catégorie elle-même ou l'une de ses sous-catégories (deux niveaux au plus).
                Path<Object> categorie = racine.get("categorie");
                predicats.add(cb.or(cb.equal(categorie.get("id"), c.getCategorie()),
                        cb.equal(categorie.get("parent").get("id"), c.getCategorie())));
            }
            return cb.and(predicats.toArray(Predicate[]::new));
        };
    }

    public static Specification<Annonce> visiblesPubliquement() {
        return (racine, requete, cb) -> racine.get("statut").in(StatutAnnonce.VISIBLES_PUBLIQUEMENT);
    }

    public static Specification<Annonce> aPourId(Long id) {
        return (racine, requete, cb) -> cb.equal(racine.get("id"), id);
    }

    public static Specification<Annonce> aPourDonneur(Long donneurId) {
        return (racine, requete, cb) -> cb.equal(racine.get("donneur").get("id"), donneurId);
    }

    public static Specification<Annonce> aPourDonneurPseudo(String pseudo) {
        return (racine, requete, cb) -> cb.equal(racine.get("donneur").get("pseudo"), pseudo);
    }

    /** Annonces publiées strictement après l'instant donné (rattrapage des notifications). */
    public static Specification<Annonce> publieesApres(Instant instant) {
        return (racine, requete, cb) -> cb.greaterThan(racine.get("datePublication"), instant);
    }

    /** {@code lower(titre) LIKE %texte%} ou {@code lower(description) LIKE %texte%}. */
    private static Predicate contientTexte(Root<Annonce> racine, CriteriaBuilder cb, String texte) {
        String motif = "%" + echapperLike(texte.toLowerCase(Locale.ROOT)) + "%";
        return cb.or(
                cb.like(cb.lower(racine.get("titre")), motif, ECHAPPEMENT),
                cb.like(cb.lower(racine.get("description")), motif, ECHAPPEMENT));
    }

    /** Les jokers saisis par l'utilisateur ({@code %}, {@code _}) sont pris littéralement. */
    static String echapperLike(String texte) {
        return texte.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** Une annonce « main propre ou envoi » convient à toute demande. */
    private static Set<ModeRemise> modesCompatibles(ModeRemise demande) {
        return EnumSet.of(demande, ModeRemise.MAIN_PROPRE_OU_ENVOI);
    }

    /**
     * Conjonction (ET logique) des mots-clés :
     * {@code id IN (SELECT a.id FROM Annonce a JOIN a.motsCles m
     * WHERE m.libelle IN (…) GROUP BY a.id HAVING COUNT(DISTINCT m.libelle) = n)}.
     */
    private static Predicate porteTousLesMotsCles(Root<Annonce> racine,
                                                  jakarta.persistence.criteria.CriteriaQuery<?> requete,
                                                  CriteriaBuilder cb, Set<String> libelles) {
        List<String> normalises = libelles.stream().map(MotCle::normaliser).distinct().toList();
        Subquery<Long> sousRequete = requete.subquery(Long.class);
        Root<Annonce> annonce = sousRequete.from(Annonce.class);
        Join<Annonce, MotCle> motCle = annonce.join("motsCles");
        Expression<String> libelle = motCle.get("libelle");
        sousRequete.select(annonce.get("id"))
                .where(libelle.in(normalises))
                .groupBy(annonce.get("id"))
                .having(cb.equal(cb.countDistinct(libelle), (long) normalises.size()));
        return racine.get("id").in(sousRequete);
    }
}
