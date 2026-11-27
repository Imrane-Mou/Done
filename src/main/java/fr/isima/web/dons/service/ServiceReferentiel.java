package fr.isima.web.dons.service;

import fr.isima.web.dons.depot.DepotAnnonce;
import fr.isima.web.dons.depot.DepotMotCle;
import fr.isima.web.dons.depot.ZoneUtilisee;
import fr.isima.web.dons.domaine.MotCle;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Référentiels en lecture seule : mots-clés (autocomplétion) et zones utilisées. */
@Service
@Transactional(readOnly = true)
public class ServiceReferentiel {

    public static final int LIMITE_MAX = 50;

    private final DepotMotCle depotMotCle;
    private final DepotAnnonce depotAnnonce;

    public ServiceReferentiel(DepotMotCle depotMotCle, DepotAnnonce depotAnnonce) {
        this.depotMotCle = depotMotCle;
        this.depotAnnonce = depotAnnonce;
    }

    /** Mots-clés commençant par {@code saisie} (normalisée comme partout ailleurs). */
    public List<MotCle> motsCles(String saisie, int limite) {
        Limit borne = Limit.of(Math.clamp(limite, 1, LIMITE_MAX));
        String prefixe = MotCle.normaliser(saisie);
        return prefixe.isEmpty()
                ? depotMotCle.findAllByOrderByLibelleAsc(borne)
                : depotMotCle.findByLibelleStartingWithOrderByLibelleAsc(prefixe, borne);
    }

    public List<ZoneUtilisee> zones(String departement) {
        return depotAnnonce.findZonesUtilisees(departement == null || departement.isBlank()
                ? null : departement.strip().toUpperCase(java.util.Locale.ROOT));
    }
}
