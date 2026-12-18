package fr.isima.web.dons.service;

import fr.isima.web.dons.depot.DepotAnnonce;
import fr.isima.web.dons.depot.DepotLot;
import fr.isima.web.dons.depot.DepotUtilisateur;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.StatutLot;
import fr.isima.web.dons.domaine.Utilisateur;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Lots d'objets d'un même donneur, cédés en une seule transaction.
 * L'invariant de donneur est porté par {@link Lot#rattacher(Annonce)} ;
 * le service ajoute les contrôles d'accès et de version.
 */
@Service
@Transactional(readOnly = true)
public class ServiceLot {

    /** Statuts visibles dans les listes publiques. */
    static final Set<StatutLot> VISIBLES = EnumSet.of(StatutLot.OUVERT, StatutLot.RESERVE);

    private final DepotLot depot;
    private final DepotAnnonce depotAnnonce;
    private final DepotUtilisateur depotUtilisateur;
    private final ServiceAnnonce serviceAnnonce;
    private final Clock horloge;

    public ServiceLot(DepotLot depot, DepotAnnonce depotAnnonce, DepotUtilisateur depotUtilisateur,
                      ServiceAnnonce serviceAnnonce, Clock horloge) {
        this.depot = depot;
        this.depotAnnonce = depotAnnonce;
        this.depotUtilisateur = depotUtilisateur;
        this.serviceAnnonce = serviceAnnonce;
        this.horloge = horloge;
    }

    // ------------------------------------------------------------------ lecture

    public Page<Lot> rechercher(Pageable pagination) {
        return charger(depot.findByStatutIn(VISIBLES, pagination));
    }

    public Page<Lot> rechercherDuDonneur(String pseudo, Pageable pagination) {
        return charger(depot.findByDonneurPseudoAndStatutIn(pseudo, VISIBLES, pagination));
    }

    /** Tous les lots de l'appelant, retirés compris. */
    public Page<Lot> rechercherMesLots(Long appelantId, Pageable pagination) {
        return charger(depot.findByDonneurId(appelantId, pagination));
    }

    /** Lot et ses annonces (donneur et mots-clés chargés). */
    public Lot consulter(Long id, Long appelantId) {
        Lot lot = depot.findAvecDonneurById(id)
                .filter(l -> l.estConsultablePar(appelantId))
                .orElseThrow(() -> RessourceIntrouvableException.de("Lot", id));
        return charger(lot);
    }

    /** Annonces de l'appelant pouvant être ajoutées à un lot. */
    public List<Annonce> annoncesRattachables(Long appelantId) {
        List<Annonce> annonces = depotAnnonce.findByDonneurIdAndLotIsNullAndStatutInOrderByTitreAsc(appelantId,
                EnumSet.of(StatutAnnonce.BROUILLON, StatutAnnonce.PUBLIEE, StatutAnnonce.RESERVEE));
        annonces.forEach(ServiceAnnonce::initialiser);
        return annonces;
    }

    public Lot consulterModifiable(Long id, Long appelantId) {
        return modifiable(id, appelantId, VersionAttendue.QUELCONQUE);
    }

    // ---------------------------------------------------------------- écriture

    /** Création, avec rattachement immédiat d'annonces de l'appelant ({@code 422} sinon). */
    @Transactional
    public Lot creer(Long donneurId, String titre, String description, Collection<Long> annonceIds) {
        Utilisateur donneur = depotUtilisateur.findById(donneurId)
                .orElseThrow(() -> RessourceIntrouvableException.de("Utilisateur", donneurId));
        Lot lot = depot.save(new Lot(donneur, titre, description));
        if (annonceIds != null) {
            annonceIds.forEach(annonceId -> lot.rattacher(annonceVisible(annonceId, donneurId)));
        }
        depot.flush();
        return charger(lot);
    }

    @Transactional
    public Lot modifier(Long id, Long appelantId, VersionAttendue attendue, String titre, String description) {
        Lot lot = modifiable(id, appelantId, attendue);
        lot.modifier(titre, description);
        return enregistrer(lot);
    }

    /** {@code PATCH} : {@code null} = inchangé ; un changement de statut se propage aux annonces. */
    @Transactional
    public Lot modifierPartiellement(Long id, Long appelantId, VersionAttendue attendue,
                                     String titre, String description, StatutLot statut) {
        Lot lot = modifiable(id, appelantId, attendue);
        lot.modifier(titre != null ? titre : lot.getTitre(), description != null ? description : lot.getDescription());
        if (statut != null) {
            lot.changerStatut(statut, Instant.now(horloge));
        }
        return enregistrer(lot);
    }

    /**
     * Retrait ({@code DELETE}), comme pour une annonce : le lot n'existe plus que pour son
     * donneur et ses annonces redeviennent libres (leur version change). Rien n'est supprimé :
     * les conversations des demandeurs à son sujet, et leurs messages, restent. Idempotent.
     */
    @Transactional
    public void retirer(Long id, Long appelantId, VersionAttendue attendue) {
        Lot lot = modifiable(id, appelantId, attendue);
        lot.changerStatut(StatutLot.RETIRE, Instant.now(horloge));
        enregistrer(lot);
    }

    /** Rattachement idempotent ; {@code 422} si l'annonce est d'un autre donneur. */
    @Transactional
    public Lot rattacher(Long lotId, Long annonceId, Long appelantId) {
        Lot lot = modifiable(lotId, appelantId, VersionAttendue.QUELCONQUE);
        lot.rattacher(annonceVisible(annonceId, appelantId));
        return enregistrer(lot);
    }

    /** Détachement idempotent. */
    @Transactional
    public Lot detacher(Long lotId, Long annonceId, Long appelantId) {
        Lot lot = modifiable(lotId, appelantId, VersionAttendue.QUELCONQUE);
        lot.getAnnonces().stream().filter(a -> a.getId().equals(annonceId)).findFirst().ifPresent(lot::detacher);
        return enregistrer(lot);
    }

    // ------------------------------------------------------------------ interne

    private Lot modifiable(Long id, Long appelantId, VersionAttendue attendue) {
        Lot lot = consulter(id, appelantId);
        if (!lot.estConstituePar(appelantId)) {
            throw new AccesRefuseException("Seul le donneur peut modifier ce lot");
        }
        attendue.verifier(lot.getVersion());
        return lot;
    }

    /** L'annonce doit exister pour l'appelant ({@code 404} sinon : un brouillon d'autrui reste invisible). */
    private Annonce annonceVisible(Long annonceId, Long appelantId) {
        return serviceAnnonce.consulter(annonceId, appelantId);
    }

    private Lot enregistrer(Lot lot) {
        Lot enregistre = depot.saveAndFlush(lot);
        return charger(enregistre);
    }

    private static Lot charger(Lot lot) {
        lot.getDonneur().getPseudo();
        lot.getAnnonces().forEach(a -> {
            a.getDonneur().getPseudo();
            ServiceAnnonce.initialiser(a);
        });
        return lot;
    }

    private static Page<Lot> charger(Page<Lot> page) {
        page.forEach(l -> l.getAnnonces().size());
        return page;
    }
}
