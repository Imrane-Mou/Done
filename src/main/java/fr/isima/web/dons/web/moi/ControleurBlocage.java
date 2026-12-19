package fr.isima.web.dons.web.moi;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.domaine.BlocageUtilisateur;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.ServiceBlocage;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.PageDto;
import fr.isima.web.dons.web.support.Pagination;
import fr.isima.web.dons.web.support.TypesMedias;
import fr.isima.web.dons.web.utilisateur.ControleurUtilisateur;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.stream.Collectors;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/**
 * Membres bloqués par l'appelant ({@code /moi/blocages}) : {@code PUT} bloque, {@code DELETE}
 * débloque (idempotents, {@code 204}, ou {@code 303} depuis un formulaire). Un blocage
 * interdit toute nouvelle conversation et tout nouveau message entre les deux membres.
 */
@Controller
@RequestMapping("/moi/blocages")
public class ControleurBlocage {

    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};
    private static final Sort TRI = Sort.by(Sort.Order.desc("dateBlocage"));

    private final ServiceBlocage service;

    public ControleurBlocage(ServiceBlocage service) {
        this.service = service;
    }

    @GetMapping(produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<PagedModel<?>> listeHal(@PageableDefault(size = 20) Pageable pagination,
                                                  @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                  ServletWebRequest requete) {
        Page<BlocageUtilisateur> page = lister(pagination, moi);
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        if (Conditionnel.nonModifie(requete, etag(page, Conditionnel.variante(media), requete.getRequest()),
                null, ConfigurationCache.PRIVE)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE)
                .body(Pagination.modele(page, page.map(ControleurBlocage::modele).getContent(), BlocageDto.class));
    }

    @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
    public String listeHtml(@PageableDefault(size = 20) Pageable pagination,
                            @AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                            ServletWebRequest requete) {
        Page<BlocageUtilisateur> page = lister(pagination, moi);
        if (Conditionnel.nonModifie(requete, etag(page, "html", requete.getRequest()), null, ConfigurationCache.PRIVE)) {
            return null;
        }
        Conditionnel.cache(requete, ConfigurationCache.PRIVE);
        modele.addAttribute("blocages", page.map(BlocageDto::de).getContent()).addAttribute("page", PageDto.de(page));
        return "moi/blocages";
    }

    /** {@code 200} si l'appelant a bloqué ce membre, {@code 404} sinon. */
    @GetMapping(value = "/{pseudo}", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<BlocageDto>> detailHal(@PathVariable String pseudo,
                                                             @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                             ServletWebRequest requete) {
        BlocageUtilisateur blocage = service.consulter(moi.getId(), pseudo);
        String etag = Conditionnel.etagFaible("blocage|" + empreinte(blocage) + "|"
                + Conditionnel.variante(TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL)));
        if (Conditionnel.nonModifie(requete, etag, blocage.getDateBlocage(), ConfigurationCache.PRIVE)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE).body(modele(blocage));
    }

    /** Blocage idempotent ; {@code 422} si l'appelant se désigne lui-même. */
    @PutMapping("/{pseudo}")
    public ResponseEntity<Void> bloquer(@PathVariable String pseudo, @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                        HttpServletRequest requete) {
        service.bloquer(moi.getId(), pseudo);
        return reponse(requete, pseudo, "membre-bloque");
    }

    /** Déblocage idempotent. */
    @DeleteMapping("/{pseudo}")
    public ResponseEntity<Void> debloquer(@PathVariable String pseudo,
                                          @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                          HttpServletRequest requete) {
        service.debloquer(moi.getId(), pseudo);
        return reponse(requete, pseudo, "membre-debloque");
    }

    // ---------------------------------------------------------------- interne

    private Page<BlocageUtilisateur> lister(Pageable pagination, UtilisateurAuthentifie moi) {
        return service.lister(moi.getId(), PageRequest.of(pagination.getPageNumber(), pagination.getPageSize(), TRI));
    }

    private static EntityModel<BlocageDto> modele(BlocageUtilisateur blocage) {
        String pseudo = blocage.getBloque().getPseudo();
        return EntityModel.of(BlocageDto.de(blocage),
                linkTo(methodOn(ControleurBlocage.class).detailHal(pseudo, null, null)).withSelfRel()
                        .andAffordance(afford(methodOn(ControleurBlocage.class).debloquer(pseudo, null, null))),
                linkTo(methodOn(ControleurUtilisateur.class).detailHal(pseudo, null)).withRel("utilisateur"));
    }

    /** Le nom affiché du membre bloqué fait partie de la représentation : sa version aussi. */
    private static String empreinte(BlocageUtilisateur blocage) {
        return blocage.getBloque().getId() + ":" + blocage.getBloque().getVersion() + ":"
                + blocage.getDateBlocage().toEpochMilli();
    }

    private static String etag(Page<BlocageUtilisateur> page, String variante, HttpServletRequest requete) {
        return Conditionnel.etagFaible(page.stream().map(ControleurBlocage::empreinte).collect(Collectors.joining(","))
                + "|" + page.getTotalElements() + "|" + variante + "|" + Conditionnel.requeteNormalisee(requete));
    }

    /** {@code 204} pour l'API ; {@code 303} vers le profil du membre (ou la liste) depuis un formulaire. */
    private static ResponseEntity<Void> reponse(HttpServletRequest requete, String pseudo, String message) {
        if (!TypesMedias.estSoumissionFormulaire(requete)) {
            return ResponseEntity.noContent().build();
        }
        ServletUriComponentsBuilder chemin = ServletUriComponentsBuilder.fromCurrentContextPath();
        if ("blocages".equals(requete.getParameter("retour"))) {
            chemin.path("/moi/blocages");
        } else {
            chemin.path("/utilisateurs/{pseudo}");
        }
        return ResponseEntity.status(HttpStatus.SEE_OTHER)
                .location(chemin.queryParam("message", message).buildAndExpand(pseudo).encode().toUri())
                .build();
    }
}
