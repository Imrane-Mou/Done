package fr.isima.web.dons.web.support;

import org.springframework.core.MethodParameter;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.LinkRelation;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.hateoas.UriTemplate;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Ajoute à toute représentation HAL le CURIE {@code dons} : la documentation d'une
 * relation {@code rel} se trouve à {@code /documentation/{rel}}. Posé ici, une fois,
 * plutôt que dans chaque assembleur.
 */
@ControllerAdvice
public class AjoutCuries implements ResponseBodyAdvice<Object> {

    public static final LinkRelation CURIES = LinkRelation.of("curies");
    public static final String NOM = "dons";

    @Override
    public boolean supports(MethodParameter type, Class<? extends HttpMessageConverter<?>> convertisseur) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object corps, MethodParameter type, MediaType media,
                                  Class<? extends HttpMessageConverter<?>> convertisseur,
                                  ServerHttpRequest requete, ServerHttpResponse reponse) {
        if (corps instanceof RepresentationModel<?> modele && !modele.hasLink(CURIES) && estHal(media)) {
            modele.add(curie());
        }
        return corps;
    }

    /** Lien {@code curies} (gabarit absolu, correct derrière un reverse proxy). */
    public static Link curie() {
        String base = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
        return Link.of(UriTemplate.of(base + "/documentation/{rel}"), CURIES).withName(NOM);
    }

    private static boolean estHal(MediaType media) {
        return media != null && (TypesMedias.HAL_TYPE.isCompatibleWith(media)
                || TypesMedias.HAL_FORMS_TYPE.isCompatibleWith(media)
                || MediaType.APPLICATION_JSON.isCompatibleWith(media));
    }
}
