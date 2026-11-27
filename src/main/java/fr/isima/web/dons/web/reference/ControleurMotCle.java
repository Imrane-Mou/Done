package fr.isima.web.dons.web.reference;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.domaine.MotCle;
import fr.isima.web.dons.service.ServiceReferentiel;
import fr.isima.web.dons.web.annonce.ControleurAnnonce;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.Pagination;
import fr.isima.web.dons.web.support.TypesMedias;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.server.core.Relation;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.util.DigestUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;

/** Autocomplétion des mots-clés : {@code /mots-cles?q=vel&limite=10} ({@code public, max-age=3600}). */
@Controller
@RequestMapping("/mots-cles")
public class ControleurMotCle {

    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};

    /** Libellé normalisé, avec un lien vers les annonces qui le portent. */
    @Relation(itemRelation = "motCle", collectionRelation = "motsCles")
    public record MotCleDto(String libelle) {
    }

    private final ServiceReferentiel service;

    public ControleurMotCle(ServiceReferentiel service) {
        this.service = service;
    }

    @GetMapping(produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<CollectionModel<?>> liste(@RequestParam(required = false) String q,
                                                    @RequestParam(defaultValue = "10") int limite,
                                                    ServletWebRequest requete) {
        List<MotCle> motsCles = service.motsCles(q, limite);
        String empreinte = motsCles.stream().map(MotCle::getLibelle).collect(Collectors.joining(","))
                + "|" + Conditionnel.variante(TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL));
        String etag = "W/\"" + DigestUtils.md5DigestAsHex(empreinte.getBytes(StandardCharsets.UTF_8)) + "\"";
        if (Conditionnel.nonModifie(requete, etag, null, ConfigurationCache.PUBLIC_LONG)) {
            return null;
        }
        List<EntityModel<MotCleDto>> contenu = motsCles.stream()
                .map(m -> EntityModel.of(new MotCleDto(m.getLibelle()), Link.of(linkTo(ControleurAnnonce.class)
                        .toUriComponentsBuilder().queryParam("motsCles", m.getLibelle()).build().toUriString(), "annonces")))
                .toList();
        Link self = Link.of(ServletUriComponentsBuilder.fromCurrentRequest().build(true).toUriString());
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PUBLIC_LONG)
                .body(Pagination.collection(contenu, MotCleDto.class, List.of(self)));
    }
}
