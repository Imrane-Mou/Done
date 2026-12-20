package fr.isima.web.dons.service;

import fr.isima.web.dons.depot.BilanAvis;
import fr.isima.web.dons.depot.DepotAnnonce;
import fr.isima.web.dons.depot.DepotAvis;
import fr.isima.web.dons.depot.DepotUtilisateur;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Avis;
import fr.isima.web.dons.domaine.Utilisateur;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Avis sur les dons effectués : le donneur évalue le bénéficiaire et réciproquement,
 * une fois chacun (règles dans {@link Avis}). Les avis sont publics : ils figurent sur
 * le profil du membre évalué.
 * <p>
 * Un membre n'a qu'un avis par don : la vérification préalable donne un message clair,
 * l'unicité {@code (annonce, auteur)} de la base (V6) tranche entre deux requêtes
 * simultanées ({@code 409} dans les deux cas).
 */
@Service
@Transactional(readOnly = true)
public class ServiceAvis {

    private final DepotAvis depot;
    private final DepotAnnonce depotAnnonce;
    private final DepotUtilisateur depotUtilisateur;

    public ServiceAvis(DepotAvis depot, DepotAnnonce depotAnnonce, DepotUtilisateur depotUtilisateur) {
        this.depot = depot;
        this.depotAnnonce = depotAnnonce;
        this.depotUtilisateur = depotUtilisateur;
    }

    /**
     * Avis de l'appelant sur l'autre partie du don de l'annonce.
     *
     * @throws RessourceIntrouvableException                 si l'annonce n'existe pas, ou n'est visible
     *                                                       ni de l'appelant ni d'une partie du don
     * @throws fr.isima.web.dons.domaine.RegleMetierException si le don n'a pas eu lieu, si l'appelant
     *                                                       n'en est pas une partie, ou si la note sort de 1 à 5
     * @throws DoublonException                              si l'appelant a déjà évalué ce don
     */
    @Transactional
    public Avis evaluer(Long annonceId, Long auteurId, int note, String commentaire) {
        Annonce annonce = annonceAccessible(annonceId, auteurId);
        Utilisateur auteur = depotUtilisateur.findById(auteurId)
                .orElseThrow(() -> RessourceIntrouvableException.de("Utilisateur", auteurId));
        Avis avis = Avis.surDon(annonce, auteur, note, commentaire);
        if (depot.existsByAnnonceIdAndAuteurId(annonceId, auteurId)) {
            throw new DoublonException("annonce", "Vous avez déjà évalué ce don : un avis est définitif");
        }
        return depot.saveAndFlush(avis);
    }

    /** Avis public. */
    public Avis consulter(Long id) {
        return depot.findAvecDetailsById(id).orElseThrow(() -> RessourceIntrouvableException.de("Avis", id));
    }

    /** Avis reçus par un membre. */
    public Page<Avis> recus(Utilisateur membre, Pageable pagination) {
        return depot.findByDestinataireId(membre.getId(), pagination);
    }

    public BilanAvis bilan(Long utilisateurId) {
        return depot.bilan(utilisateurId);
    }

    /** Avis d'un don (deux au plus), dans l'ordre de leur dépôt. */
    public List<Avis> duDon(Long annonceId, Long appelantId) {
        annonceAccessible(annonceId, appelantId);
        return depot.findByAnnonceIdOrderByDateCreation(annonceId);
    }

    /** Vrai si l'appelant a déjà évalué ce don. */
    public boolean aEvalue(Long annonceId, Long appelantId) {
        return appelantId != null && depot.existsByAnnonceIdAndAuteurId(annonceId, appelantId);
    }

    /**
     * Les parties d'un don y accèdent même si l'annonce a été retirée depuis (le donneur
     * ne peut pas fermer l'évaluation en la retirant) ; pour tout autre membre, une
     * annonce invisible est introuvable.
     */
    private Annonce annonceAccessible(Long annonceId, Long appelantId) {
        return depotAnnonce.findById(annonceId)
                .filter(a -> a.estConsultablePar(appelantId) || Avis.autrePartie(a, appelantId) != null)
                .orElseThrow(() -> RessourceIntrouvableException.de("Annonce", annonceId));
    }
}
