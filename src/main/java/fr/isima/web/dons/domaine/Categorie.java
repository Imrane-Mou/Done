package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Catégorie d'annonces, sur <b>deux niveaux</b> : une catégorie racine (« Maison »)
 * et ses sous-catégories (« Meubles »). Une annonce appartient à une seule catégorie,
 * de l'un ou l'autre niveau ; rechercher une catégorie racine inclut ses sous-catégories.
 * <p>
 * Invariants de la hiérarchie, vérifiés par {@link #rattacherA(Categorie)} :
 * <ul>
 *   <li>le parent d'une sous-catégorie est une catégorie racine ;</li>
 *   <li>une catégorie qui a des sous-catégories reste une racine.</li>
 * </ul>
 * Ensemble, ils excluent tout cycle (A → B → A exigerait que B soit à la fois racine
 * et sous-catégorie). Les écritures concurrentes sont ordonnées par
 * {@code ServiceCategorie}, qui verrouille les catégories concernées.
 */
@Entity
@Table(name = "categorie")
public class Categorie extends EntiteBase {

    /** « Divers », créée par la migration V6 : catégorie des annonces qui n'en précisent pas. */
    public static final long ID_PAR_DEFAUT = 1L;

    @NotBlank
    @Size(min = 2, max = 60)
    @Column(nullable = false, unique = true, length = 60)
    private String nom;

    @Size(max = 500)
    @Column(length = 500)
    private String description;

    /** Une catégorie inactive n'accueille plus de nouvelle annonce ; les existantes la gardent. */
    @Column(nullable = false)
    private boolean active = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "categorie_parent_id")
    private Categorie parent;

    @OneToMany(mappedBy = "parent")
    @OrderBy("nom")
    private List<Categorie> sousCategories = new ArrayList<>();

    /** Réservé à JPA. */
    protected Categorie() {
    }

    public Categorie(String nom, String description, Categorie parent) {
        modifier(nom, description);
        rattacherA(parent);
    }

    public void modifier(String nom, String description) {
        this.nom = nom == null ? null : nom.strip();
        this.description = description == null || description.isBlank() ? null : description.strip();
    }

    /**
     * Place la catégorie sous {@code nouveauParent}, ou à la racine s'il est {@code null}.
     *
     * @throws RegleMetierException si la catégorie deviendrait sa propre parente, si le parent
     *                              est lui-même une sous-catégorie, ou si la catégorie a des
     *                              sous-catégories (elle doit rester une racine)
     */
    public void rattacherA(Categorie nouveauParent) {
        if (nouveauParent == null) {
            detacherDuParent();
            return;
        }
        if (nouveauParent == this || (getId() != null && getId().equals(nouveauParent.getId()))) {
            throw new RegleMetierException("Une catégorie ne peut pas être sa propre catégorie parente");
        }
        if (nouveauParent.getParent() != null) {
            throw new RegleMetierException("La catégorie parente doit être une catégorie principale "
                    + "(deux niveaux au plus)");
        }
        if (!sousCategories.isEmpty()) {
            throw new RegleMetierException("Une catégorie qui a des sous-catégories ne peut pas devenir "
                    + "une sous-catégorie");
        }
        if (nouveauParent.equals(parent)) {
            return;
        }
        detacherDuParent();
        parent = nouveauParent;
        nouveauParent.ajouterSousCategorie(this);
    }

    /*
     * Le parent peut être un proxy Hibernate : on lui parle par des méthodes (que le proxy
     * délègue à l'entité chargée), jamais en lisant ses champs.
     */
    void ajouterSousCategorie(Categorie sousCategorie) {
        sousCategories.add(sousCategorie);
    }

    void retirerSousCategorie(Categorie sousCategorie) {
        sousCategories.remove(sousCategorie);
    }

    private void detacherDuParent() {
        if (parent != null) {
            parent.retirerSousCategorie(this);
            parent = null;
        }
    }

    public void activer(boolean active) {
        this.active = active;
    }

    /** Peut recevoir une nouvelle annonce : active, comme sa catégorie parente. */
    public boolean estSelectionnable() {
        return active && (parent == null || parent.isActive());
    }

    public boolean estRacine() {
        return parent == null;
    }

    public String getNom() {
        return nom;
    }

    public String getDescription() {
        return description;
    }

    public boolean isActive() {
        return active;
    }

    public Categorie getParent() {
        return parent;
    }

    public List<Categorie> getSousCategories() {
        return Collections.unmodifiableList(sousCategories);
    }

    @Override
    public String toString() {
        return "Categorie#" + getId() + "[" + Objects.toString(nom) + "]";
    }
}
