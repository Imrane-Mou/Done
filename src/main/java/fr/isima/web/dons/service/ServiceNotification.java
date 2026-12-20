package fr.isima.web.dons.service;

import fr.isima.web.dons.depot.DepotAnnonce;
import fr.isima.web.dons.depot.DepotConversation;
import fr.isima.web.dons.depot.DepotNotification;
import fr.isima.web.dons.depot.DepotRechercheSauvegardee;
import fr.isima.web.dons.depot.DepotUtilisateur;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Conversation;
import fr.isima.web.dons.domaine.Notification;
import fr.isima.web.dons.domaine.RechercheSauvegardee;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.service.evenement.AnnoncePubliee;
import fr.isima.web.dons.service.evenement.AnnonceReservee;
import fr.isima.web.dons.service.evenement.MessageEnvoye;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import static fr.isima.web.dons.config.ConfigurationNotifications.EXECUTEUR;
import static fr.isima.web.dons.depot.SpecificationsAnnonce.aPourId;
import static fr.isima.web.dons.depot.SpecificationsAnnonce.correspondA;
import static fr.isima.web.dons.depot.SpecificationsAnnonce.publieesApres;

/**
 * Notification des nouvelles annonces correspondant aux recherches sauvegardées
 * et des messages reçus.
 * <p>
 * La correspondance est évaluée par <b>la même {@code Specification}</b> que la
 * recherche interactive ({@code correspondA(criteres).and(aPourId(id))}) : une
 * recherche sauvegardée ne peut pas notifier autre chose que ce qu'elle afficherait.
 * L'unicité {@code (destinataire, recherche, annonce)} rend l'opération idempotente.
 * <p>
 * Les écouteurs s'exécutent hors du fil de la requête ({@code @Async}, cf.
 * {@code ConfigurationNotifications}) : la requête n'attend ni les notifications ni les courriels.
 */
@Service
@Transactional(readOnly = true)
public class ServiceNotification {

    private static final Logger JOURNAL = LoggerFactory.getLogger(ServiceNotification.class);

    private final DepotNotification depot;
    private final DepotRechercheSauvegardee depotRecherche;
    private final DepotAnnonce depotAnnonce;
    private final DepotConversation depotConversation;
    private final DepotUtilisateur depotUtilisateur;
    private final ExpediteurNotification expediteur;
    private final Clock horloge;

    public ServiceNotification(DepotNotification depot, DepotRechercheSauvegardee depotRecherche,
                               DepotAnnonce depotAnnonce, DepotConversation depotConversation,
                               DepotUtilisateur depotUtilisateur, ExpediteurNotification expediteur, Clock horloge) {
        this.depot = depot;
        this.depotRecherche = depotRecherche;
        this.depotAnnonce = depotAnnonce;
        this.depotConversation = depotConversation;
        this.depotUtilisateur = depotUtilisateur;
        this.expediteur = expediteur;
        this.horloge = horloge;
    }

    // ------------------------------------------------------ moteur de notification

    /**
     * Déclenché <b>après validation</b> de la publication (aucune notification pour une
     * publication annulée), dans une transaction distincte. Un échec ici n'annule pas
     * la publication déjà validée : il est journalisé, le rattrapage pourra le rejouer.
     */
    @Async(EXECUTEUR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void surAnnoncePubliee(AnnoncePubliee evenement) {
        try {
            notifierPourAnnonce(evenement.annonceId());
        } catch (RuntimeException e) {
            JOURNAL.error("Échec de la notification de l'annonce {}", evenement.annonceId(), e);
        }
    }

    /**
     * Un message a été envoyé : le destinataire est notifié (si son interrupteur
     * global le permet), au plus une notification non lue par conversation.
     */
    @Async(EXECUTEUR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void surMessageEnvoye(MessageEnvoye evenement) {
        try {
            notifierMessage(evenement.conversationId(), evenement.destinataireId());
        } catch (DataIntegrityViolationException e) {
            // Deux messages au même instant : l'autre envoi a créé la notification non lue,
            // la base refuse la seconde (unicité V7). Rien à signaler : annulation silencieuse.
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            JOURNAL.debug("Notification du message {} déjà présente (envoi simultané)", evenement.messageId());
        } catch (RuntimeException e) {
            JOURNAL.error("Échec de la notification du message {}", evenement.messageId(), e);
        }
    }

    /** Une annonce vient d'être réservée : le bénéficiaire est prévenu (même logique d'échec que ci-dessus). */
    @Async(EXECUTEUR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void surAnnonceReservee(AnnonceReservee evenement) {
        try {
            notifierReservation(evenement.annonceId(), evenement.beneficiaireId());
        } catch (RuntimeException e) {
            JOURNAL.error("Échec de la notification de la réservation de l'annonce {}", evenement.annonceId(), e);
        }
    }

    /** @return vrai si une notification a été créée (le bénéficiaire peut l'avoir désactivée sur son compte) */
    @Transactional
    public boolean notifierReservation(Long annonceId, Long beneficiaireId) {
        Annonce annonce = depotAnnonce.findById(annonceId).orElse(null);
        Utilisateur beneficiaire = depotUtilisateur.findById(beneficiaireId).orElse(null);
        if (annonce == null || beneficiaire == null || !beneficiaire.isActif()
                || !beneficiaire.isNotificationsActivees()) {
            return false;
        }
        expediteur.expedier(depot.save(Notification.annonceReservee(beneficiaire, annonce)));
        return true;
    }

    @Transactional
    public boolean notifierMessage(Long conversationId, Long destinataireId) {
        Conversation conversation = depotConversation.findById(conversationId).orElse(null);
        Utilisateur destinataire = depotUtilisateur.findById(destinataireId).orElse(null);
        if (conversation == null || destinataire == null || !destinataire.isActif()
                || !destinataire.isNotificationsActivees()
                || depot.existsByDestinataireIdAndConversationIdAndLueFalse(destinataireId, conversationId)) {
            return false;
        }
        expediteur.expedier(depot.save(Notification.nouveauMessage(destinataire, conversation)));
        return true;
    }

    /** @return le nombre de notifications créées */
    @Transactional
    public int notifierPourAnnonce(Long annonceId) {
        Annonce annonce = depotAnnonce.findById(annonceId).orElse(null);
        if (annonce == null) {
            return 0;
        }
        Long donneurId = annonce.getDonneur().getId();
        int creees = 0;
        for (RechercheSauvegardee recherche : depotRecherche.findCandidatesPourNotification(donneurId)) {
            if (notifierSiCorrespond(recherche, annonce)) {
                creees++;
            }
        }
        return creees;
    }

    /**
     * Rattrapage : rejoue, pour chaque recherche active, les annonces publiées depuis
     * sa dernière vérification (redémarrage, échec ponctuel…). Idempotent.
     */
    @Transactional
    public int rattraper() {
        Instant maintenant = Instant.now(horloge);
        int creees = 0;
        for (RechercheSauvegardee recherche : depotRecherche.findActivesPourRattrapage()) {
            Instant depuis = recherche.getDerniereVerification() == null
                    ? recherche.getDateCreation() : recherche.getDerniereVerification();
            List<Annonce> annonces = depotAnnonce.findAll(correspondA(recherche.getCriteres()).and(publieesApres(depuis)));
            for (Annonce annonce : annonces) {
                if (notifierSiCorrespond(recherche, annonce)) {
                    creees++;
                }
            }
            recherche.marquerVerifiee(maintenant);
        }
        return creees;
    }

    private boolean notifierSiCorrespond(RechercheSauvegardee recherche, Annonce annonce) {
        if (!recherche.peutNotifierPour(annonce.getDonneur().getId()) || !recherche.getProprietaire().isActif()) {
            return false;
        }
        Long destinataireId = recherche.getProprietaire().getId();
        if (depot.existsByDestinataireIdAndRechercheIdAndAnnonceId(destinataireId, recherche.getId(), annonce.getId())) {
            return false;
        }
        if (!depotAnnonce.exists(correspondA(recherche.getCriteres()).and(aPourId(annonce.getId())))) {
            return false;
        }
        Notification notification = depot.save(Notification.nouvelleAnnonce(recherche, annonce));
        expediteur.expedier(notification);
        return true;
    }

    // ---------------------------------------------------------------- ressource

    /** @param lue {@code null} : toutes ; sinon filtre sur l'état de lecture */
    public Page<Notification> lister(Long destinataireId, Boolean lue, Pageable pagination) {
        Page<Notification> page = lue == null
                ? depot.findByDestinataireId(destinataireId, pagination)
                : depot.findByDestinataireIdAndLue(destinataireId, lue, pagination);
        page.forEach(ServiceNotification::charger);
        return page;
    }

    public long compterNonLues(Long destinataireId) {
        return depot.countByDestinataireIdAndLueFalse(destinataireId);
    }

    /** Ressource personnelle : la notification d'un autre utilisateur est « introuvable ». */
    public Notification consulter(Long id, Long destinataireId) {
        return depot.findById(id).filter(n -> n.estDestineeA(destinataireId)).map(ServiceNotification::charger)
                .orElseThrow(() -> RessourceIntrouvableException.de("Notification", id));
    }

    @Transactional
    public Notification marquerLue(Long id, Long destinataireId, VersionAttendue attendue) {
        Notification notification = consulter(id, destinataireId);
        attendue.verifier(notification.getVersion());
        notification.marquerLue();
        return charger(depot.saveAndFlush(notification));
    }

    @Transactional
    public void supprimer(Long id, Long destinataireId, VersionAttendue attendue) {
        Notification notification = consulter(id, destinataireId);
        attendue.verifier(notification.getVersion());
        depot.delete(notification);
    }

    /** Vide la liste des notifications de l'utilisateur. */
    @Transactional
    public int vider(Long destinataireId) {
        return depot.supprimerToutes(destinataireId);
    }

    private static Notification charger(Notification notification) {
        if (notification.getAnnonce() != null) {
            notification.getAnnonce().getTitre();
        }
        if (notification.getRecherche() != null) {
            notification.getRecherche().getNom();
        }
        if (notification.getConversation() != null) {
            notification.getConversation().getId();
        }
        return notification;
    }
}
