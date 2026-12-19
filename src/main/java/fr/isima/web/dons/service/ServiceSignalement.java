package fr.isima.web.dons.service;

import fr.isima.web.dons.depot.DepotSignalement;
import fr.isima.web.dons.depot.DepotUtilisateur;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.MotifSignalement;
import fr.isima.web.dons.domaine.Signalement;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.StatutSignalement;
import fr.isima.web.dons.domaine.Utilisateur;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Signalements d'annonces ou de membres, et leur traitement par un administrateur.
 * <p>
 * Un membre a au plus un signalement <i>en attente</i> par cible : la vérification préalable
 * donne un message clair, la contrainte d'unicité de la base (V6) tranche entre deux
 * requêtes simultanées ({@code 409} dans les deux cas). Une décision est définitive ;
 * retenir un signalement applique sa sanction une seule fois :
 * <ul>
 *   <li>annonce : retirée (statut {@code RETIREE}) ;</li>
 *   <li>membre : compte suspendu (connexion refusée, jetons révoqués).</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class ServiceSignalement {

    private final DepotSignalement depot;
    private final DepotUtilisateur depotUtilisateur;
    private final ServiceAnnonce serviceAnnonce;
    private final Clock horloge;

    public ServiceSignalement(DepotSignalement depot, DepotUtilisateur depotUtilisateur,
                              ServiceAnnonce serviceAnnonce, Clock horloge) {
        this.depot = depot;
        this.depotUtilisateur = depotUtilisateur;
        this.serviceAnnonce = serviceAnnonce;
        this.horloge = horloge;
    }

    // ---------------------------------------------------------------- écriture

    /** @throws RessourceIntrouvableException si l'annonce n'existe pas ou n'est pas visible par l'auteur */
    @Transactional
    public Signalement signalerAnnonce(Long auteurId, Long annonceId, MotifSignalement motif, String description) {
        Annonce annonce = serviceAnnonce.consulter(annonceId, auteurId);
        Utilisateur auteur = utilisateur(auteurId);
        if (depot.existsByAuteurIdAndAnnonceIdAndStatut(auteurId, annonceId, StatutSignalement.EN_ATTENTE)) {
            throw new DoublonException("annonce",
                    "Vous avez déjà signalé cette annonce : votre signalement est en cours d'examen");
        }
        return depot.saveAndFlush(Signalement.surAnnonce(auteur, annonce, motif, description));
    }

    /** @throws RessourceIntrouvableException si aucun membre ne porte ce pseudo */
    @Transactional
    public Signalement signalerUtilisateur(Long auteurId, String pseudo, MotifSignalement motif, String description) {
        Utilisateur signale = depotUtilisateur.findByPseudo(pseudo)
                .orElseThrow(() -> RessourceIntrouvableException.de("Utilisateur", pseudo));
        Utilisateur auteur = utilisateur(auteurId);
        if (depot.existsByAuteurIdAndUtilisateurSignaleIdAndStatut(auteurId, signale.getId(),
                StatutSignalement.EN_ATTENTE)) {
            throw new DoublonException("utilisateur",
                    "Vous avez déjà signalé ce membre : votre signalement est en cours d'examen");
        }
        return depot.saveAndFlush(Signalement.surUtilisateur(auteur, signale, motif, description));
    }

    /**
     * Décision d'un administrateur ({@code RETENU} ou {@code REJETE}), conditionnelle
     * ({@code If-Match}). Redonner la même décision est sans effet ; en changer est refusé.
     *
     * @throws AccesRefuseException                                   si l'appelant n'est pas administrateur
     * @throws fr.isima.web.dons.domaine.TransitionInterditeException si le signalement a reçu une autre décision
     */
    @Transactional
    public Signalement traiter(Long id, Long administrateurId, VersionAttendue attendue, StatutSignalement decision) {
        Utilisateur administrateur = administrateur(administrateurId);
        Signalement signalement = depot.findAvecDetailsById(id)
                .orElseThrow(() -> RessourceIntrouvableException.de("Signalement", id));
        attendue.verifier(signalement.getVersion());
        Instant maintenant = Instant.now(horloge);
        if (signalement.traiter(decision, administrateur, maintenant) && decision == StatutSignalement.RETENU) {
            sanctionner(signalement, maintenant);
        }
        return depot.saveAndFlush(signalement);
    }

    // ------------------------------------------------------------------ lecture

    /** File de modération : administrateurs seulement ; {@code statut} facultatif. */
    public Page<Signalement> lister(Long appelantId, StatutSignalement statut, Pageable pagination) {
        administrateur(appelantId);
        return statut == null ? depot.findAllBy(pagination) : depot.findByStatut(statut, pagination);
    }

    /** Un signalement n'est visible que de son auteur et des administrateurs (sinon « introuvable »). */
    public Signalement consulter(Long id, Long appelantId) {
        return depot.findAvecDetailsById(id)
                .filter(s -> s.estAuteur(appelantId) || estAdministrateur(appelantId))
                .orElseThrow(() -> RessourceIntrouvableException.de("Signalement", id));
    }

    public boolean estAdministrateur(Long utilisateurId) {
        return utilisateurId != null
                && depotUtilisateur.findById(utilisateurId).map(Utilisateur::estAdministrateur).orElse(false);
    }

    // ---------------------------------------------------------------- interne

    /** Conséquence d'un signalement retenu (appliquée une seule fois, au moment de la décision). */
    private static void sanctionner(Signalement signalement, Instant maintenant) {
        if (signalement.concerneUneAnnonce()) {
            Annonce annonce = signalement.getAnnonce();
            if (annonce.getStatut() != StatutAnnonce.RETIREE) {
                annonce.changerStatut(StatutAnnonce.RETIREE, maintenant);
            }
        } else {
            signalement.getUtilisateurSignale().suspendre();
        }
    }

    private Utilisateur utilisateur(Long id) {
        return depotUtilisateur.findById(id).orElseThrow(() -> RessourceIntrouvableException.de("Utilisateur", id));
    }

    private Utilisateur administrateur(Long id) {
        Utilisateur utilisateur = utilisateur(id);
        if (!utilisateur.estAdministrateur()) {
            throw new AccesRefuseException("Réservé aux administrateurs");
        }
        return utilisateur;
    }
}
