package fr.isima.web.dons.web.support;

import org.springframework.data.domain.Page;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.LinkRelation;
import org.springframework.hateoas.PagedModel;
import org.springframework.hateoas.server.core.EmbeddedWrapper;
import org.springframework.hateoas.server.core.EmbeddedWrappers;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * Collections paginées HAL : bloc {@code page} et liens {@code self}, {@code first},
 * {@code prev}, {@code next}, {@code last}. Les liens partent de l'URL de la requête
 * courante — <b>tous les filtres sont conservés</b>, seuls {@code page} et {@code size}
 * changent — et honorent les en-têtes {@code X-Forwarded-*} du reverse proxy.
 */
public final class Pagination {

    private Pagination() {
    }

    /**
     * @param type type des éléments : une page vide est rendue {@code "_embedded": {"annonces": []}}
     *             plutôt que sans {@code _embedded}, pour que les clients n'aient pas de cas particulier
     */
    public static <T> PagedModel<?> modele(Page<?> page, List<EntityModel<T>> contenu, Class<T> type) {
        PagedModel.PageMetadata metadonnees = new PagedModel.PageMetadata(
                page.getSize(), page.getNumber(), page.getTotalElements(), page.getTotalPages());
        if (contenu.isEmpty()) {
            EmbeddedWrapper vide = new EmbeddedWrappers(false).emptyCollectionOf(type);
            return PagedModel.of(List.of(vide), metadonnees, liens(page));
        }
        return PagedModel.of(contenu, metadonnees, liens(page));
    }

    /** Collection non paginée (sous-collection de taille bornée), {@code _embedded} vide rendu explicitement. */
    public static <T> CollectionModel<?> collection(List<EntityModel<T>> contenu, Class<T> type, List<Link> liens) {
        if (contenu.isEmpty()) {
            return CollectionModel.of(List.of(new EmbeddedWrappers(false).emptyCollectionOf(type)), liens);
        }
        return CollectionModel.of(contenu, liens);
    }

    /** Liens de navigation de la page (aussi utilisés par la variante HTML). */
    public static List<Link> liens(Page<?> page) {
        List<Link> liens = new ArrayList<>();
        int derniere = Math.max(page.getTotalPages() - 1, 0);
        liens.add(lien(page, page.getNumber(), IanaLinkRelations.SELF));
        liens.add(lien(page, 0, IanaLinkRelations.FIRST));
        if (page.hasPrevious()) {
            liens.add(lien(page, page.getNumber() - 1, IanaLinkRelations.PREV));
        }
        if (page.hasNext()) {
            liens.add(lien(page, page.getNumber() + 1, IanaLinkRelations.NEXT));
        }
        liens.add(lien(page, derniere, IanaLinkRelations.LAST));
        return liens;
    }

    private static Link lien(Page<?> page, int numero, LinkRelation relation) {
        // build(true) : la chaîne de requête d'origine est déjà encodée, on ne la ré-encode pas.
        String uri = ServletUriComponentsBuilder.fromCurrentRequest()
                .replaceQueryParam("page", numero)
                .replaceQueryParam("size", page.getSize())
                .build(true)
                .toUriString();
        return Link.of(uri, relation);
    }
}
