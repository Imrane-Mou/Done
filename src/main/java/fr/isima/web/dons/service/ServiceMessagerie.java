package fr.isima.web.dons.service;

import fr.isima.web.dons.depot.DepotConversation;
import fr.isima.web.dons.depot.DepotMessage;
import fr.isima.web.dons.depot.DepotUtilisateur;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Conversation;
import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.domaine.Message;
import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.service.evenement.MessageEnvoye;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Messagerie interne entre demandeur et donneur, à propos d'une annonce ou d'un
 * lot. Seuls les participants accèdent à une conversation : pour les autres, elle est
 * introuvable ({@code 404}), comme un brouillon ou une recherche d'autrui — un tiers
 * n'apprend même pas qu'elle existe.
 */
@Service
@Transactional(readOnly = true)
public class ServiceMessagerie {

    /** Conversation ouverte, ou déjà existante pour ce demandeur et ce sujet. */
    public record Ouverture(Conversation conversation, boolean creee) {
    }

    private final DepotConversation depot;
    private final DepotMessage depotMessage;
    private final DepotUtilisateur depotUtilisateur;
    private final ServiceAnnonce serviceAnnonce;
    private final ServiceLot serviceLot;
    private final ServiceBlocage serviceBlocage;
    private final ApplicationEventPublisher evenements;
    private final Clock horloge;

    public ServiceMessagerie(DepotConversation depot, DepotMessage depotMessage, DepotUtilisateur depotUtilisateur,
                             ServiceAnnonce serviceAnnonce, ServiceLot serviceLot, ServiceBlocage serviceBlocage,
                             ApplicationEventPublisher evenements, Clock horloge) {
        this.depot = depot;
        this.depotMessage = depotMessage;
        this.depotUtilisateur = depotUtilisateur;
        this.serviceAnnonce = serviceAnnonce;
        this.serviceLot = serviceLot;
        this.serviceBlocage = serviceBlocage;
        this.evenements = evenements;
        this.horloge = horloge;
    }

    /** Vrai si l'appelant ou son interlocuteur a bloqué l'autre : la conversation n'accepte plus de message. */
    public boolean echangesBloques(Conversation conversation, Long appelantId) {
        return serviceBlocage.existeEntre(appelantId, conversation.interlocuteurDe(appelantId).getId());
    }

    // ------------------------------------------------------------------ lecture

    /** Conversations de l'appelant, éventuellement restreintes à une annonce ou un lot. */
    public Page<Conversation> mesConversations(Long appelantId, Long annonceId, Long lotId, Pageable pagination) {
        Page<Conversation> page = depot.findParticipant(appelantId, annonceId, lotId, pagination);
        page.forEach(ServiceMessagerie::charger);
        return page;
    }

    /** Messages reçus non lus, par conversation. */
    public Map<Long, Long> nonLus(Long lecteurId, Collection<Long> conversationIds) {
        Map<Long, Long> resultat = new HashMap<>();
        if (!conversationIds.isEmpty()) {
            depotMessage.compterNonLus(conversationIds, lecteurId)
                    .forEach(ligne -> resultat.put((Long) ligne[0], (Long) ligne[1]));
        }
        return resultat;
    }

    /** @throws RessourceIntrouvableException si elle n'existe pas ou si l'appelant n'y participe pas */
    public Conversation consulter(Long id, Long appelantId) {
        return depot.findAvecParticipantsById(id)
                .filter(conversation -> conversation.aPourParticipant(appelantId))
                .map(ServiceMessagerie::charger)
                .orElseThrow(() -> RessourceIntrouvableException.de("Conversation", id));
    }

    public Page<Message> messages(Long conversationId, Long appelantId, Pageable pagination) {
        consulter(conversationId, appelantId);
        return depotMessage.findByConversationId(conversationId, pagination);
    }

    public long nombreMessages(Long conversationId) {
        return depotMessage.countByConversationId(conversationId);
    }

    public Message message(Long conversationId, Long messageId, Long appelantId) {
        consulter(conversationId, appelantId);
        return depotMessage.findById(messageId)
                .filter(m -> m.getConversation().getId().equals(conversationId))
                .map(m -> {
                    m.getAuteur().getPseudo();
                    return m;
                })
                .orElseThrow(() -> RessourceIntrouvableException.de("Message", messageId));
    }

    // ---------------------------------------------------------------- écriture

    /**
     * Ouvre une conversation sur une annonce <b>ou</b> un lot ; idempotent : si elle
     * existe déjà pour ce demandeur, elle est renvoyée telle quelle.
     */
    @Transactional
    public Ouverture ouvrir(Long appelantId, Long annonceId, Long lotId) {
        if ((annonceId == null) == (lotId == null)) {
            throw new RegleMetierException("Une conversation porte sur une annonce ou sur un lot (exactement un des deux)");
        }
        Optional<Conversation> existante = annonceId != null
                ? depot.findByAnnonceIdAndInitiateurId(annonceId, appelantId)
                : depot.findByLotIdAndInitiateurId(lotId, appelantId);
        if (existante.isPresent()) {
            return new Ouverture(consulter(existante.get().getId(), appelantId), false);
        }
        Utilisateur initiateur = depotUtilisateur.findById(appelantId)
                .orElseThrow(() -> RessourceIntrouvableException.de("Utilisateur", appelantId));
        Conversation conversation;
        if (annonceId != null) {
            Annonce annonce = serviceAnnonce.consulter(annonceId, appelantId);
            conversation = Conversation.surAnnonce(annonce, initiateur);
        } else {
            Lot lot = serviceLot.consulter(lotId, appelantId);
            conversation = Conversation.surLot(lot, initiateur);
        }
        verifierEchangesPermis(conversation, appelantId);
        return new Ouverture(charger(depot.saveAndFlush(conversation)), true);
    }

    /**
     * Envoie un message ; répondre vaut accusé de lecture des messages reçus.
     * L'autre participant est notifié après validation.
     */
    @Transactional
    public Message envoyer(Long conversationId, Long appelantId, String contenu) {
        Conversation conversation = consulter(conversationId, appelantId);
        verifierEchangesPermis(conversation, appelantId);
        depotMessage.marquerLusPour(conversationId, appelantId, Instant.now(horloge));
        Utilisateur auteur = depotUtilisateur.getReferenceById(appelantId);
        Message message = depotMessage.saveAndFlush(new Message(conversation, auteur, contenu));
        Conversation gere = depot.findById(conversationId).orElseThrow();
        gere.noterMessage(message.getDateEnvoi());
        Utilisateur destinataire = gere.interlocuteurDe(appelantId);
        evenements.publishEvent(new MessageEnvoye(message.getId(), conversationId, destinataire.getId()));
        message.getAuteur().getPseudo();
        return message;
    }

    /**
     * Accusé de lecture explicite, sans répondre : marque lus les messages reçus par
     * l'appelant. Consulter une conversation ne marque rien ({@code GET} reste sûr).
     */
    @Transactional
    public void marquerLus(Long conversationId, Long appelantId, VersionAttendue attendue) {
        Conversation conversation = consulter(conversationId, appelantId);
        attendue.verifier(conversation.getVersion());
        depotMessage.marquerLusPour(conversationId, appelantId, Instant.now(horloge));
    }

    /**
     * Règle du blocage : aucune nouvelle conversation ni aucun nouveau message entre deux membres
     * dont l'un a bloqué l'autre ; une conversation existante reste lisible. Un compte suspendu
     * ne reçoit plus de message non plus.
     *
     * @throws AccesRefuseException ({@code 403}) si un blocage existe, dans un sens ou dans l'autre,
     *                              ou si l'interlocuteur est suspendu
     */
    private void verifierEchangesPermis(Conversation conversation, Long appelantId) {
        if (!conversation.interlocuteurDe(appelantId).isActif()) {
            throw new AccesRefuseException("Ce compte est suspendu : vous ne pouvez plus lui écrire");
        }
        if (echangesBloques(conversation, appelantId)) {
            throw new AccesRefuseException("Vous ne pouvez plus échanger de messages avec ce membre : "
                    + "l'un de vous a bloqué l'autre");
        }
    }

    private static Conversation charger(Conversation conversation) {
        conversation.getInitiateur().getPseudo();
        conversation.getDestinataire().getPseudo();
        if (conversation.getAnnonce() != null) {
            conversation.getAnnonce().getTitre();
        }
        if (conversation.getLot() != null) {
            conversation.getLot().getTitre();
        }
        return conversation;
    }
}
