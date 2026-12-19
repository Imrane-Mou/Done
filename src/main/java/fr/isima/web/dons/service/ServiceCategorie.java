package fr.isima.web.dons.service;

import fr.isima.web.dons.depot.DepotCategorie;
import fr.isima.web.dons.depot.DepotUtilisateur;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.Utilisateur;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Catégories d'annonces : lecture publique, écriture réservée aux administrateurs.
 * <p>
 * <b>Concurrence.</b> Les invariants de la hiérarchie (deux niveaux, pas de cycle) portent
 * sur plusieurs lignes : la catégorie modifiée et sa nouvelle parente. Chaque écriture
 * verrouille donc ces lignes ({@code SELECT … FOR UPDATE}) <i>avant</i> de les lire, dans
 * l'ordre croissant des identifiants (pas d'interblocage) ; deux écritures qui partagent une
 * catégorie s'exécutent l'une après l'autre, et la seconde voit l'état laissé par la
 * première. Retirer une sous-catégorie à son ancienne parente ne peut violer aucun
 * invariant : cette dernière n'est pas verrouillée.
 */
@Service
@Transactional(readOnly = true)
public class ServiceCategorie {

    private final DepotCategorie depot;
    private final DepotUtilisateur depotUtilisateur;

    public ServiceCategorie(DepotCategorie depot, DepotUtilisateur depotUtilisateur) {
        this.depot = depot;
        this.depotUtilisateur = depotUtilisateur;
    }

    /** Toutes les catégories (quelques dizaines), triées par nom, chacune avec sa parente. */
    public List<Categorie> toutes() {
        return depot.findAllAvecParent();
    }

    public Categorie consulter(Long id) {
        return depot.findAvecParentById(id).orElseThrow(() -> RessourceIntrouvableException.de("Catégorie", id));
    }

    @Transactional
    public Categorie creer(Long appelantId, DonneesCategorie donnees) {
        verifierAdministrateur(appelantId);
        Categorie parent = donnees.parent() == null ? null : verrouiller(donnees.parent()).getFirst();
        verifierNomLibre(donnees.nom(), null);
        Categorie categorie = new Categorie(donnees.nom(), donnees.description(), parent);
        categorie.activer(donnees.active());
        return depot.saveAndFlush(categorie);
    }

    /** Remplacement complet : nom, description, parente et activation. */
    @Transactional
    public Categorie remplacer(Long id, Long appelantId, VersionAttendue attendue, DonneesCategorie donnees) {
        verifierAdministrateur(appelantId);
        List<Categorie> verrouillees = verrouiller(id, donnees.parent());
        Categorie categorie = verrouillees.stream().filter(c -> c.getId().equals(id)).findFirst().orElseThrow();
        Categorie parent = donnees.parent() == null ? null
                : verrouillees.stream().filter(c -> c.getId().equals(donnees.parent())).findFirst().orElseThrow();
        attendue.verifier(categorie.getVersion());
        verifierNomLibre(donnees.nom(), categorie);
        categorie.modifier(donnees.nom(), donnees.description());
        categorie.rattacherA(parent);
        categorie.activer(donnees.active());
        return depot.saveAndFlush(categorie);
    }

    /**
     * Verrouille les catégories désignées, par identifiant croissant, avant toute autre lecture.
     *
     * @throws RessourceIntrouvableException si la catégorie modifiée n'existe pas
     * @throws RegleMetierException          si la catégorie parente n'existe pas
     */
    private List<Categorie> verrouiller(Long... ids) {
        Long modifiee = ids.length > 1 ? ids[0] : null;
        return Stream.of(ids).filter(Objects::nonNull).distinct().sorted()
                .map(id -> depot.findVerrouilleeById(id).orElseThrow(() -> id.equals(modifiee)
                        ? RessourceIntrouvableException.de("Catégorie", id)
                        : new RegleMetierException("Catégorie parente inconnue : " + id)))
                .toList();
    }

    /** Noms uniques sans distinction de casse (la base garantit l'unicité exacte). */
    private void verifierNomLibre(String nom, Categorie modifiee) {
        String candidat = nom == null ? "" : nom.strip();
        depot.findByNomIgnoreCase(candidat)
                .filter(existante -> !existante.equals(modifiee))
                .ifPresent(existante -> {
                    throw new DoublonException("nom", "Une catégorie s'appelle déjà « " + existante.getNom() + " »");
                });
    }

    private void verifierAdministrateur(Long appelantId) {
        Utilisateur appelant = depotUtilisateur.findById(appelantId)
                .orElseThrow(() -> RessourceIntrouvableException.de("Utilisateur", appelantId));
        if (!appelant.estAdministrateur()) {
            throw new AccesRefuseException("Réservé aux administrateurs");
        }
    }
}
