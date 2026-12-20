package fr.isima.web.dons.web.moi;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.RechercheSauvegardee;
import fr.isima.web.dons.web.categorie.ArbreCategories;
import org.springframework.hateoas.server.core.Relation;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Représentation d'une recherche sauvegardée. Les critères sont au même niveau que
 * le nom : {@code PUT} accepte exactement ce que {@code GET} renvoie.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Relation(itemRelation = "recherche", collectionRelation = "recherches")
public record RechercheDto(
        Long id,
        String nom,
        String texte,
        String codePostal,
        String departement,
        Set<Etat> etats,
        ModeRemise modeRemise,
        Set<String> motsCles,
        Boolean uniquementEnLot,
        Long categorie,
        boolean notificationsActivees,
        Instant dateCreation,
        Instant dateModification
) {

    public static RechercheDto de(RechercheSauvegardee recherche) {
        CritereRecherche c = recherche.getCriteres();
        return new RechercheDto(recherche.getId(), recherche.getNom(), c.getTexte(), c.getCodePostal(),
                c.getDepartement(), c.getEtats(), c.getModeRemise(), c.getMotsCles(), c.getUniquementEnLot(),
                c.getCategorie(), recherche.isNotificationsActivees(), recherche.getDateCreation(), recherche.getDateModification());
    }

    /** Résumé lisible des critères, pour l'interface HTML ; {@code categories} donne le nom de la catégorie. */
    @JsonIgnore
    public String resume(ArbreCategories categories) {
        List<String> parties = new ArrayList<>();
        if (texte != null) {
            parties.add("« " + texte + " »");
        }
        if (categorie != null) {
            String nom = categories == null ? null : categories.nom(categorie);
            parties.add("catégorie : " + (nom == null ? "n° " + categorie : nom));
        }
        if (departement != null) {
            parties.add("département " + departement);
        }
        if (codePostal != null) {
            parties.add("code postal " + codePostal);
        }
        if (etats != null && !etats.isEmpty()) {
            parties.add("état : " + etats.stream().map(Etat::getLibelle).collect(Collectors.joining(", ")));
        }
        if (modeRemise != null) {
            parties.add(modeRemise.getLibelle().toLowerCase());
        }
        if (motsCles != null && !motsCles.isEmpty()) {
            parties.add("mots-clés : " + String.join(", ", motsCles));
        }
        if (uniquementEnLot != null) {
            parties.add(uniquementEnLot ? "lots uniquement" : "hors lots");
        }
        return parties.isEmpty() ? "toutes les annonces" : String.join(" · ", parties);
    }
}
