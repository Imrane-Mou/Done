package fr.isima.web.dons.service;

import fr.isima.web.dons.depot.DepotCategorie;
import fr.isima.web.dons.depot.DepotRechercheSauvegardee;
import fr.isima.web.dons.depot.DepotUtilisateur;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.RechercheSauvegardee;
import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.Utilisateur;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Recherches sauvegardées d'un utilisateur. Leurs critères sont un
 * {@link CritereRecherche}, exécuté par la même {@code Specification} que la
 * recherche interactive et le moteur de notification.
 */
@Service
@Transactional(readOnly = true)
public class ServiceRecherche {

    private final DepotRechercheSauvegardee depot;
    private final DepotUtilisateur depotUtilisateur;
    private final DepotCategorie depotCategorie;
    private final Clock horloge;

    public ServiceRecherche(DepotRechercheSauvegardee depot, DepotUtilisateur depotUtilisateur,
                            DepotCategorie depotCategorie, Clock horloge) {
        this.depot = depot;
        this.depotUtilisateur = depotUtilisateur;
        this.depotCategorie = depotCategorie;
        this.horloge = horloge;
    }

    public Page<RechercheSauvegardee> lister(Long proprietaireId, Pageable pagination) {
        Page<RechercheSauvegardee> page = depot.findByProprietaireId(proprietaireId, pagination);
        page.forEach(ServiceRecherche::charger);
        return page;
    }

    /** Ressource personnelle : celle d'un autre utilisateur est « introuvable ». */
    public RechercheSauvegardee consulter(Long id, Long appelantId) {
        return depot.findById(id)
                .filter(r -> r.appartientA(appelantId))
                .map(ServiceRecherche::charger)
                .orElseThrow(() -> RessourceIntrouvableException.de("Recherche", id));
    }

    @Transactional
    public RechercheSauvegardee creer(Long proprietaireId, String nom, CritereRecherche criteres,
                                      boolean notificationsActivees) {
        if (depot.existsByProprietaireIdAndNom(proprietaireId, nom.strip())) {
            throw new DoublonException("nom", "Vous avez déjà une recherche nommée « " + nom.strip() + " »");
        }
        verifierCategorie(criteres);
        Utilisateur proprietaire = depotUtilisateur.findById(proprietaireId)
                .orElseThrow(() -> RessourceIntrouvableException.de("Utilisateur", proprietaireId));
        RechercheSauvegardee recherche = new RechercheSauvegardee(proprietaire, nom, criteres, Instant.now(horloge));
        recherche.activerNotifications(notificationsActivees);
        return charger(depot.saveAndFlush(recherche));
    }

    /** Remplacement complet (nom, critères, notifications). */
    @Transactional
    public RechercheSauvegardee remplacer(Long id, Long appelantId, VersionAttendue attendue, String nom,
                                          CritereRecherche criteres, boolean notificationsActivees) {
        RechercheSauvegardee recherche = modifiable(id, appelantId, attendue);
        verifierNomLibre(recherche, nom);
        verifierCategorie(criteres);
        recherche.modifier(nom, criteres);
        recherche.activerNotifications(notificationsActivees);
        return charger(depot.saveAndFlush(recherche));
    }

    /** Modification partielle ; {@code criteres} (déjà fusionnés par l'appelant) remplace les critères s'il est fourni. */
    @Transactional
    public RechercheSauvegardee modifierPartiellement(Long id, Long appelantId, VersionAttendue attendue, String nom,
                                                      CritereRecherche criteres, Boolean notificationsActivees) {
        RechercheSauvegardee recherche = modifiable(id, appelantId, attendue);
        if (nom != null) {
            verifierNomLibre(recherche, nom);
        }
        verifierCategorie(criteres);
        recherche.modifier(nom, criteres);
        if (notificationsActivees != null) {
            recherche.activerNotifications(notificationsActivees);
        }
        return charger(depot.saveAndFlush(recherche));
    }

    @Transactional
    public void supprimer(Long id, Long appelantId, VersionAttendue attendue) {
        depot.delete(modifiable(id, appelantId, attendue));
    }

    private RechercheSauvegardee modifiable(Long id, Long appelantId, VersionAttendue attendue) {
        RechercheSauvegardee recherche = consulter(id, appelantId);
        attendue.verifier(recherche.getVersion());
        return recherche;
    }

    private void verifierNomLibre(RechercheSauvegardee recherche, String nom) {
        if (!nom.strip().equals(recherche.getNom())
                && depot.existsByProprietaireIdAndNom(recherche.getProprietaire().getId(), nom.strip())) {
            throw new DoublonException("nom", "Vous avez déjà une recherche nommée « " + nom.strip() + " »");
        }
    }

    /** Une catégorie inexistante est une erreur de l'appelant ({@code 422}), pas un conflit. */
    private void verifierCategorie(CritereRecherche criteres) {
        if (criteres != null && criteres.getCategorie() != null && !depotCategorie.existsById(criteres.getCategorie())) {
            throw new RegleMetierException("Catégorie inconnue : " + criteres.getCategorie());
        }
    }

    private static RechercheSauvegardee charger(RechercheSauvegardee recherche) {
        recherche.getCriteres().getEtats().size();
        recherche.getCriteres().getMotsCles().size();
        return recherche;
    }
}
