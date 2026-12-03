package fr.isima.web.dons.service;

import fr.isima.web.dons.depot.DepotFavori;
import fr.isima.web.dons.depot.DepotUtilisateur;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Favori;
import fr.isima.web.dons.domaine.FavoriId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;

/**
 * Favoris : ensemble (utilisateur, annonce) dont la clé primaire composite rend
 * l'ajout et le retrait naturellement idempotents.
 */
@Service
@Transactional(readOnly = true)
public class ServiceFavori {

    private final DepotFavori depot;
    private final DepotUtilisateur depotUtilisateur;
    private final ServiceAnnonce serviceAnnonce;

    public ServiceFavori(DepotFavori depot, DepotUtilisateur depotUtilisateur, ServiceAnnonce serviceAnnonce) {
        this.depot = depot;
        this.depotUtilisateur = depotUtilisateur;
        this.serviceAnnonce = serviceAnnonce;
    }

    public boolean estEnFavori(Long utilisateurId, Long annonceId) {
        return utilisateurId != null && depot.existsById(new FavoriId(utilisateurId, annonceId));
    }

    /** Parmi les annonces données, celles en favori (une requête, pour toute une page). */
    public Set<Long> favorisParmi(Long utilisateurId, Collection<Long> annonceIds) {
        if (utilisateurId == null || annonceIds.isEmpty()) {
            return Set.of();
        }
        return depot.findAnnonceIdsEnFavori(utilisateurId, annonceIds);
    }

    public Page<Favori> lister(Long utilisateurId, Pageable pagination) {
        Page<Favori> page = depot.findConsultables(utilisateurId, pagination);
        page.forEach(f -> ServiceAnnonce.initialiser(f.getAnnonce()));
        return page;
    }

    /** @throws RessourceIntrouvableException si l'annonce n'est pas en favori */
    public Favori consulter(Long utilisateurId, Long annonceId) {
        Optional<Favori> favori = depot.findById(new FavoriId(utilisateurId, annonceId));
        favori.ifPresent(f -> ServiceAnnonce.initialiser(f.getAnnonce()));
        return favori.orElseThrow(() -> RessourceIntrouvableException.de("Favori", annonceId));
    }

    /**
     * Ajout idempotent : sans effet si l'annonce est déjà en favori.
     *
     * @return vrai si le favori vient d'être créé
     */
    @Transactional
    public boolean ajouter(Long utilisateurId, Long annonceId) {
        Annonce annonce = serviceAnnonce.consulter(annonceId, utilisateurId);
        if (depot.existsById(new FavoriId(utilisateurId, annonceId))) {
            return false;
        }
        depot.saveAndFlush(new Favori(depotUtilisateur.getReferenceById(utilisateurId), annonce));
        return true;
    }

    /** Retrait idempotent. */
    @Transactional
    public void retirer(Long utilisateurId, Long annonceId) {
        depot.deleteById(new FavoriId(utilisateurId, annonceId));
    }
}
