package fr.isima.web.dons.domaine;

import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import org.hibernate.proxy.HibernateProxy;

/**
 * Comportement commun à toutes les entités identifiées par un {@code Long}.
 * <ul>
 *   <li>identifiant généré par la base ({@code IDENTITY}) ;</li>
 *   <li>{@code @Version} : verrouillage optimiste <b>et</b> source des ETag ;</li>
 *   <li>égalité fondée sur l'identifiant uniquement (compatible avec les proxys Hibernate).</li>
 * </ul>
 */
@MappedSuperclass
public abstract class EntiteBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    public Long getId() {
        return id;
    }

    public Long getVersion() {
        return version;
    }

    @Override
    public boolean equals(Object autre) {
        if (this == autre) {
            return true;
        }
        if (autre == null || classeEffective(this) != classeEffective(autre)) {
            return false;
        }
        Long autreId = ((EntiteBase) autre).getId();
        return getId() != null && getId().equals(autreId);
    }

    /** Constant par classe : stable avant et après l'attribution de l'identifiant. */
    @Override
    public int hashCode() {
        return classeEffective(this).hashCode();
    }

    private static Class<?> classeEffective(Object objet) {
        return objet instanceof HibernateProxy proxy
                ? proxy.getHibernateLazyInitializer().getPersistentClass()
                : objet.getClass();
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "#" + getId();
    }
}
