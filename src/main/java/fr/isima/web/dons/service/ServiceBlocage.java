package fr.isima.web.dons.service;

import fr.isima.web.dons.depot.DepotBlocage;
import fr.isima.web.dons.depot.DepotUtilisateur;
import fr.isima.web.dons.domaine.BlocageId;
import fr.isima.web.dons.domaine.BlocageUtilisateur;
import fr.isima.web.dons.domaine.Utilisateur;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Blocage entre membres. <b>Règle</b> : dès qu'un des deux a bloqué l'autre, aucune
 * nouvelle conversation ni aucun nouveau message entre eux, dans un sens comme dans
 * l'autre ({@link ServiceMessagerie}) ; l'historique reste lisible. Le blocage n'a pas
 * d'autre effet (annonces, profils et recherches restent publics).
 */
@Service
@Transactional(readOnly = true)
public class ServiceBlocage {

    private final DepotBlocage depot;
    private final DepotUtilisateur depotUtilisateur;

    public ServiceBlocage(DepotBlocage depot, DepotUtilisateur depotUtilisateur) {
        this.depot = depot;
        this.depotUtilisateur = depotUtilisateur;
    }

    /** Membres bloqués par l'appelant. */
    public Page<BlocageUtilisateur> lister(Long bloqueurId, Pageable pagination) {
        return depot.findByIdBloqueurId(bloqueurId, pagination);
    }

    /** @throws RessourceIntrouvableException si le membre n'existe pas ou n'est pas bloqué par l'appelant */
    public BlocageUtilisateur consulter(Long bloqueurId, String pseudo) {
        Utilisateur bloque = membre(pseudo);
        return depot.findById(new BlocageId(bloqueurId, bloque.getId()))
                .orElseThrow(() -> RessourceIntrouvableException.de("Blocage", pseudo));
    }

    /** L'appelant a-t-il bloqué ce membre ? ({@code false} pour un appelant anonyme) */
    public boolean aBloque(Long bloqueurId, Long bloqueId) {
        return bloqueurId != null && depot.existsById(new BlocageId(bloqueurId, bloqueId));
    }

    /** L'un des deux membres a-t-il bloqué l'autre ? */
    public boolean existeEntre(Long premier, Long second) {
        return premier != null && second != null && depot.existeEntre(premier, second);
    }

    /**
     * Blocage idempotent.
     *
     * @return vrai si le blocage vient d'être créé
     * @throws fr.isima.web.dons.domaine.RegleMetierException si l'appelant se désigne lui-même
     */
    @Transactional
    public boolean bloquer(Long bloqueurId, String pseudo) {
        Utilisateur bloque = membre(pseudo);
        if (depot.existsById(new BlocageId(bloqueurId, bloque.getId()))) {
            return false;
        }
        depot.saveAndFlush(new BlocageUtilisateur(depotUtilisateur.getReferenceById(bloqueurId), bloque));
        return true;
    }

    /** Déblocage idempotent. */
    @Transactional
    public void debloquer(Long bloqueurId, String pseudo) {
        depot.deleteById(new BlocageId(bloqueurId, membre(pseudo).getId()));
    }

    private Utilisateur membre(String pseudo) {
        return depotUtilisateur.findByPseudo(pseudo)
                .orElseThrow(() -> RessourceIntrouvableException.de("Utilisateur", pseudo));
    }
}
