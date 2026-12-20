package fr.isima.web.dons.web.messagerie;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.domaine.Conversation;
import fr.isima.web.dons.domaine.Message;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.ServiceMessagerie;
import fr.isima.web.dons.service.VersionAttendue;
import fr.isima.web.dons.web.annonce.ControleurAnnonce;
import fr.isima.web.dons.web.lot.ControleurLot;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.PageDto;
import fr.isima.web.dons.web.support.Pagination;
import fr.isima.web.dons.web.support.Redirections;
import fr.isima.web.dons.web.support.TypesMedias;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.LinkRelation;
import org.springframework.hateoas.PagedModel;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.hateoas.mediatype.hal.HalModelBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.DigestUtils;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.ModelAndView;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/**
 * Messagerie interne ({@code /conversations/**}), réservée aux participants, jamais
 * en cache partagé. {@code POST /conversations} est idempotent : {@code 303 See Other}
 * vers la conversation existante plutôt qu'un doublon. Les messages reçus sont marqués
 * lus par une réponse ou par {@code PATCH {"lu": true}} ; jamais par une lecture.
 */
@Controller
@RequestMapping("/conversations")
public class ControleurConversation {

    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};
    static final LinkRelation MESSAGES = LinkRelation.of("messages");
    static final String TYPE = "conversation";
    static final String MERGE_PATCH = "application/merge-patch+json";
    private static final int MESSAGES_PAR_PAGE = 50;
    private static final Sort TRI_CONVERSATIONS = Sort.by(Sort.Order.desc("dernierMessageLe"), Sort.Order.desc("id"));
    private static final Sort TRI_MESSAGES = Sort.by(Sort.Order.asc("dateEnvoi"), Sort.Order.asc("id"));

    /** Corps de {@code PATCH /conversations/{id}} : {@code {"lu": true}}. */
    public record ModificationConversation(Boolean lu) {
    }

    private final ServiceMessagerie service;

    public ControleurConversation(ServiceMessagerie service) {
        this.service = service;
    }

    // ================================================================== HAL

    @GetMapping(produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<PagedModel<?>> listeHal(@RequestParam(name = "annonce", required = false) Long annonceId,
                                                  @RequestParam(name = "lot", required = false) Long lotId,
                                                  @PageableDefault(size = 20) Pageable pagination,
                                                  @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                  ServletWebRequest requete) {
        Page<Conversation> page = lister(annonceId, lotId, pagination, moi);
        Map<Long, Long> nonLus = service.nonLus(moi.getId(), page.map(Conversation::getId).getContent());
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        if (Conditionnel.nonModifie(requete, etagListe(page, nonLus, Conditionnel.variante(media), requete),
                Conditionnel.derniereModification(page, Conversation::getDernierMessageLe), ConfigurationCache.PRIVE)) {
            return null;
        }
        PagedModel<?> modele = Pagination.modele(page,
                page.map(c -> resume(c, moi.getId(), nonLus.getOrDefault(c.getId(), 0L))).getContent(),
                ConversationDto.class);
        modele.mapLink(IanaLinkRelations.SELF,
                lien -> lien.andAffordance(afford(methodOn(ControleurConversation.class).ouvrir(null, null))));
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE).body(modele);
    }

    /** {@code 201} à la création ; {@code 303 See Other} vers la conversation si elle existe déjà. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<RepresentationModel<?>> ouvrir(@RequestBody DemandeConversation demande,
                                                         @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        ServiceMessagerie.Ouverture ouverture = service.ouvrir(moi.getId(), demande.getAnnonceId(), demande.getLotId());
        Conversation conversation = ouverture.conversation();
        Link self = lienSelf(conversation.getId());
        if (!ouverture.creee()) {
            return ResponseEntity.status(HttpStatus.SEE_OTHER).location(self.toUri()).build();
        }
        return ResponseEntity.created(self.toUri()).body(detail(conversation, moi.getId(), List.of()));
    }

    @GetMapping(value = "/{id}", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<RepresentationModel<?>> detailHal(@PathVariable Long id,
                                                            @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                            ServletWebRequest requete) {
        Conversation conversation = service.consulter(id, moi.getId());
        Page<Message> messages = service.messages(id, moi.getId(), PageRequest.of(0, MESSAGES_PAR_PAGE, TRI_MESSAGES));
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        if (Conditionnel.nonModifie(requete, etag(conversation, messages, Conditionnel.variante(media), moi),
                conversation.getDernierMessageLe(), ConfigurationCache.PRIVE)) {
            return null;
        }
        List<EntityModel<MessageDto>> modeles = messages.map(m -> modele(m, moi.getId())).getContent();
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE).body(detail(conversation, moi.getId(), modeles));
    }

    @GetMapping(value = "/{id}/messages", produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<PagedModel<?>> messagesHal(@PathVariable Long id,
                                                     @PageableDefault(size = MESSAGES_PAR_PAGE) Pageable pagination,
                                                     @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                     ServletWebRequest requete) {
        Conversation conversation = service.consulter(id, moi.getId());
        Page<Message> page = service.messages(id, moi.getId(),
                PageRequest.of(pagination.getPageNumber(), pagination.getPageSize(), TRI_MESSAGES));
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        if (Conditionnel.nonModifie(requete, etag(conversation, page, "messages-" + Conditionnel.variante(media), moi),
                conversation.getDernierMessageLe(), ConfigurationCache.PRIVE)) {
            return null;
        }
        PagedModel<?> modele = Pagination.modele(page, page.map(m -> modele(m, moi.getId())).getContent(), MessageDto.class);
        modele.add(lienSelf(id).withRel("conversation"));
        modele.mapLink(IanaLinkRelations.SELF,
                lien -> lien.andAffordance(afford(methodOn(ControleurConversation.class).envoyer(id, null, null))));
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE).body(modele);
    }

    @GetMapping(value = "/{id}/messages/{messageId}",
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<MessageDto>> messageHal(@PathVariable Long id, @PathVariable Long messageId,
                                                              @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                              ServletWebRequest requete) {
        Message message = service.message(id, messageId, moi.getId());
        String etag = Conditionnel.etagRessource("message", messageId, message.getVersion(),
                TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL));
        if (Conditionnel.nonModifie(requete, etag, message.getDateEnvoi(), ConfigurationCache.PRIVE)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PRIVE).body(modele(message, moi.getId()));
    }

    /** Envoi d'un message : {@code 201} + {@code Location} ; l'autre participant est notifié. */
    @PostMapping(value = "/{id}/messages", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<MessageDto>> envoyer(@PathVariable Long id,
                                                           @Valid @RequestBody NouveauMessage message,
                                                           @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        Message envoye = service.envoyer(id, moi.getId(), message.getContenu());
        EntityModel<MessageDto> modele = modele(envoye, moi.getId());
        return ResponseEntity.created(modele.getRequiredLink(IanaLinkRelations.SELF).toUri()).body(modele);
    }

    /**
     * Accusé de lecture explicite : {@code {"lu": true}} marque lus les messages reçus, sans
     * répondre. {@code If-Match} est facultatif, comme pour l'ajout d'une photo : marquer lu
     * n'écrase aucune donnée. S'il est présent, il est vérifié ({@code 412}).
     */
    @PatchMapping(value = "/{id}", consumes = {MERGE_PATCH, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<Void> marquerLus(@PathVariable Long id, @RequestBody ModificationConversation modification,
                                           @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                           HttpServletRequest requete) {
        accuserLecture(id, modification.lu(), moi, requete);
        return ResponseEntity.noContent().build();
    }

    // ================================================================= HTML

    @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
    public String listeHtml(@RequestParam(name = "annonce", required = false) Long annonceId,
                            @RequestParam(name = "lot", required = false) Long lotId,
                            @PageableDefault(size = 20) Pageable pagination,
                            @AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                            ServletWebRequest requete) {
        Page<Conversation> page = lister(annonceId, lotId, pagination, moi);
        Map<Long, Long> nonLus = service.nonLus(moi.getId(), page.map(Conversation::getId).getContent());
        if (Conditionnel.nonModifie(requete, etagListe(page, nonLus, "html", requete),
                Conditionnel.derniereModification(page, Conversation::getDernierMessageLe), ConfigurationCache.PRIVE)) {
            return null;
        }
        Conditionnel.cache(requete, ConfigurationCache.PRIVE);
        modele.addAttribute("conversations",
                        page.map(c -> ConversationDto.de(c, moi.getId(), nonLus.getOrDefault(c.getId(), 0L))).getContent())
                .addAttribute("page", PageDto.de(page));
        return "messagerie/liste";
    }

    /** Le fil s'ouvre sur sa dernière page (messages les plus récents). */
    @GetMapping(value = "/{id}", produces = MediaType.TEXT_HTML_VALUE)
    public String detailHtml(@PathVariable Long id, @RequestParam(required = false) Integer page,
                             @AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                             ServletWebRequest requete) {
        Conversation conversation = service.consulter(id, moi.getId());
        int numero = page != null ? Math.max(page, 0)
                : (int) Math.max(0, (service.nombreMessages(id) - 1) / MESSAGES_PAR_PAGE);
        Page<Message> messages = service.messages(id, moi.getId(),
                PageRequest.of(numero, MESSAGES_PAR_PAGE, TRI_MESSAGES));
        // Le bouton « Marquer comme lu » dépend des messages non lus de toutes les pages.
        long nonLus = service.nonLus(moi.getId(), List.of(id)).getOrDefault(id, 0L);
        // Un blocage remplace le formulaire de réponse par un avertissement.
        boolean bloquee = service.echangesBloques(conversation, moi.getId());
        if (Conditionnel.nonModifie(requete, etag(conversation, messages, "html-n" + nonLus + (bloquee ? "-b" : ""), moi),
                conversation.getDernierMessageLe(), ConfigurationCache.PRIVE)) {
            return null;
        }
        Conditionnel.cache(requete, ConfigurationCache.PRIVE);
        modele.addAttribute("bloquee", bloquee)
                .addAttribute("conversation", ConversationDto.de(conversation, moi.getId(), nonLus))
                .addAttribute("messages", messages.map(m -> MessageDto.de(m, moi.getId())).getContent())
                .addAttribute("page", PageDto.de(messages));
        if (!modele.containsAttribute("nouveauMessage")) {
            modele.addAttribute("nouveauMessage", new NouveauMessage());
        }
        return "messagerie/conversation";
    }

    /** « Contacter le donneur » : {@code 303} vers la conversation, nouvelle ou existante. */
    @PostMapping(consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView ouvrirDepuisFormulaire(@ModelAttribute DemandeConversation demande,
                                               @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        Conversation conversation = service.ouvrir(moi.getId(), demande.getAnnonceId(), demande.getLotId()).conversation();
        return Redirections.voirAutre("/conversations/{id}", conversation.getId());
    }

    @PostMapping(value = "/{id}/messages", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView envoyerDepuisFormulaire(@PathVariable Long id,
                                                @Valid @ModelAttribute("nouveauMessage") NouveauMessage message,
                                                BindingResult erreurs,
                                                @AuthenticationPrincipal UtilisateurAuthentifie moi, Model modele,
                                                ServletWebRequest requete) {
        if (erreurs.hasErrors()) {
            ModelAndView vue = new ModelAndView(detailHtml(id, null, moi, modele, requete), modele.asMap());
            vue.setStatus(HttpStatus.BAD_REQUEST);
            return vue;
        }
        service.envoyer(id, moi.getId(), message.getContenu());
        return Redirections.voirAutre("/conversations/{id}#dernier", id);
    }

    /** {@code _method=PATCH} : « Marquer comme lu », puis retour au fil. */
    @PatchMapping(value = "/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView marquerLusDepuisFormulaire(@PathVariable Long id,
                                                   @RequestParam(defaultValue = "true") boolean lu,
                                                   @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                   HttpServletRequest requete) {
        accuserLecture(id, lu, moi, requete);
        return Redirections.voirAutre("/conversations/{id}", id);
    }

    // ---------------------------------------------------------------- interne

    private void accuserLecture(Long id, Boolean lu, UtilisateurAuthentifie moi, HttpServletRequest requete) {
        VersionAttendue attendue = Conditionnel.versionAttendueFacultative(requete, TYPE, id);
        if (Boolean.TRUE.equals(lu)) {
            service.marquerLus(id, moi.getId(), attendue);
        } else {
            // Un message reçu ne redevient pas « non lu » : opération sans effet, accès vérifié.
            service.consulter(id, moi.getId());
        }
    }

    private Page<Conversation> lister(Long annonceId, Long lotId, Pageable pagination, UtilisateurAuthentifie moi) {
        return service.mesConversations(moi.getId(), annonceId, lotId,
                PageRequest.of(pagination.getPageNumber(), pagination.getPageSize(), TRI_CONVERSATIONS));
    }

    /** {@code /conversations?annonce={id}} : conversations de l'appelant sur cette annonce. */
    public static Link lienConversationsAnnonce(Long annonceId) {
        return Link.of(linkTo(ControleurConversation.class).toUriComponentsBuilder().queryParam("annonce", annonceId)
                .build().toUriString(), "conversations");
    }

    public static Link lienConversationsLot(Long lotId) {
        return Link.of(linkTo(ControleurConversation.class).toUriComponentsBuilder().queryParam("lot", lotId)
                .build().toUriString(), "conversations");
    }

    private static Link lienSelf(Long id) {
        return linkTo(methodOn(ControleurConversation.class).detailHal(id, null, null)).withSelfRel();
    }

    private static List<Link> liens(Conversation conversation) {
        Long id = conversation.getId();
        List<Link> liens = new ArrayList<>(List.of(
                lienSelf(id).andAffordance(afford(methodOn(ControleurConversation.class).envoyer(id, null, null)))
                        .andAffordance(afford(methodOn(ControleurConversation.class).marquerLus(id, null, null, null))),
                linkTo(ControleurConversation.class).slash(id).slash("messages").withRel(MESSAGES),
                linkTo(ControleurConversation.class).withRel(IanaLinkRelations.COLLECTION)));
        if (conversation.getAnnonce() != null) {
            liens.add(linkTo(methodOn(ControleurAnnonce.class).detailHal(conversation.getAnnonce().getId(), null, null))
                    .withRel("annonce"));
        } else {
            liens.add(linkTo(methodOn(ControleurLot.class).detailHal(conversation.getLot().getId(), null, null))
                    .withRel("lot"));
        }
        return liens;
    }

    private static EntityModel<ConversationDto> resume(Conversation conversation, Long appelantId, Long nonLus) {
        return EntityModel.of(ConversationDto.de(conversation, appelantId, nonLus), liens(conversation));
    }

    private static RepresentationModel<?> detail(Conversation conversation, Long appelantId,
                                                 List<EntityModel<MessageDto>> messages) {
        return HalModelBuilder.halModelOf(ConversationDto.de(conversation, appelantId, null))
                .links(liens(conversation))
                .embed(messages, MESSAGES)
                .build();
    }

    private static EntityModel<MessageDto> modele(Message message, Long appelantId) {
        Long conversationId = message.getConversation().getId();
        return EntityModel.of(MessageDto.de(message, appelantId),
                linkTo(methodOn(ControleurConversation.class).messageHal(conversationId, message.getId(), null, null))
                        .withSelfRel(),
                lienSelf(conversationId).withRel("conversation"));
    }

    /** Fil de messages : empreinte des messages (lus/non lus compris) et perspective du lecteur. */
    private static String etag(Conversation conversation, Page<Message> messages, String variante,
                               UtilisateurAuthentifie moi) {
        String empreinte = messages.stream().map(m -> m.getId() + ":" + m.getVersion())
                .collect(Collectors.joining(",")) + "|" + messages.getTotalElements() + "|" + messages.getNumber();
        return Conditionnel.etagRessource(TYPE, conversation.getId(), conversation.getVersion(),
                DigestUtils.md5DigestAsHex(empreinte.getBytes(StandardCharsets.UTF_8)).substring(0, 10)
                        + "-" + variante + "-u" + moi.getId());
    }

    private static String etagListe(Page<Conversation> page, Map<Long, Long> nonLus, String variante,
                                    ServletWebRequest requete) {
        String composition = page.stream()
                .map(c -> c.getId() + ":" + c.getDernierMessageLe().toEpochMilli() + ":" + nonLus.getOrDefault(c.getId(), 0L))
                .collect(Collectors.joining(","));
        return Conditionnel.etagCollection(page, variante,
                Conditionnel.requeteNormalisee(requete.getRequest()) + "|" + composition);
    }
}
