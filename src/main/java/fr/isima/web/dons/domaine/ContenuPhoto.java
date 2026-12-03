package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.util.Objects;

/**
 * Octets d'une {@link Photo}, dans une table à part : charger une annonce et ses
 * photos (métadonnées) ne lit jamais les images. Ils ne sont lus que pour servir
 * la photo elle-même.
 * <p>
 * Le lien avec la photo n'est porté que par la base (clé étrangère
 * {@code ON DELETE CASCADE}), pas par une association JPA : une association
 * empêcherait Hibernate de supprimer la photo orpheline tant que ce contenu est
 * présent dans la session. Retirer la photo de son annonce supprime donc aussi ses
 * octets, sans les charger.
 */
@Entity
@Table(name = "photo_contenu")
public class ContenuPhoto implements Persistable<Long> {

    /** Identifiant de la photo (clé primaire partagée). */
    @Id
    @Column(name = "photo_id")
    private Long photoId;

    @Column(nullable = false, updatable = false)
    private byte[] octets;

    /** Identifiant attribué par l'application : {@code persist} direct, sans {@code SELECT} préalable. */
    @Transient
    private boolean nouveau = true;

    /** Réservé à JPA. */
    protected ContenuPhoto() {
    }

    public ContenuPhoto(Photo photo, byte[] octets) {
        this.photoId = Objects.requireNonNull(Objects.requireNonNull(photo, "photo").getId(),
                "la photo doit être enregistrée avant son contenu");
        this.octets = Objects.requireNonNull(octets, "octets");
    }

    @Override
    public Long getId() {
        return photoId;
    }

    @Override
    public boolean isNew() {
        return nouveau;
    }

    @PostLoad
    @PostPersist
    void marquerEnregistre() {
        nouveau = false;
    }

    public byte[] getOctets() {
        return octets;
    }
}
