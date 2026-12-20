package fr.isima.web.dons.web.categorie;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import fr.isima.web.dons.domaine.Categorie;
import org.springframework.hateoas.server.core.Relation;

/**
 * Représentation d'une catégorie. La parente est désignée par son identifiant (et par
 * le lien {@code parent}) : la représentation ne dépend que de la version de la catégorie.
 *
 * @param selectionnable peut recevoir une nouvelle annonce (active, comme sa parente) ;
 *                       réservé aux vues HTML, un client d'API le déduit de {@code active}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Relation(itemRelation = "categorie", collectionRelation = "categories")
public record CategorieDto(
        Long id,
        String nom,
        String description,
        boolean active,
        Long parentId,
        @JsonIgnore boolean selectionnable
) {

    /** La parente doit être chargée (ou absente) : {@link Categorie#estSelectionnable()} la lit. */
    public static CategorieDto de(Categorie categorie) {
        Categorie parent = categorie.getParent();
        return new CategorieDto(categorie.getId(), categorie.getNom(), categorie.getDescription(),
                categorie.isActive(), parent == null ? null : parent.getId(), categorie.estSelectionnable());
    }
}
