package fr.isima.web.dons.web.support;

import org.springframework.data.domain.Page;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.LinkRelation;

import java.util.List;

/**
 * Pagination d'une page HTML : mêmes liens que la représentation HAL
 * (filtres conservés), sous une forme directement utilisable par les gabarits.
 */
public record PageDto(int numero, int taille, long totalElements, int totalPages,
                      String premiere, String precedente, String suivante, String derniere) {

    public static PageDto de(Page<?> page) {
        List<Link> liens = Pagination.liens(page);
        return new PageDto(page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages(),
                href(liens, IanaLinkRelations.FIRST), href(liens, IanaLinkRelations.PREV),
                href(liens, IanaLinkRelations.NEXT), href(liens, IanaLinkRelations.LAST));
    }

    private static String href(List<Link> liens, LinkRelation relation) {
        return liens.stream().filter(l -> l.hasRel(relation)).map(Link::getHref).findFirst().orElse(null);
    }
}
