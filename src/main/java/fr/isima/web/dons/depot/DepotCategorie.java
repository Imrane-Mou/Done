package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.Categorie;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DepotCategorie extends JpaRepository<Categorie, Long> {

    Optional<Categorie> findByNomIgnoreCase(String nom);

    @EntityGraph(attributePaths = "parent")
    Optional<Categorie> findAvecParentById(Long id);

    /** Toute la hiérarchie (quelques dizaines de lignes), triée par nom, parents chargés. */
    @Query("select c from Categorie c left join fetch c.parent order by c.nom")
    List<Categorie> findAllAvecParent();

    /**
     * Lecture verrouillée ({@code SELECT … FOR UPDATE}) : deux modifications concurrentes
     * de la hiérarchie qui touchent une même catégorie s'exécutent l'une après l'autre.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Categorie c where c.id = :id")
    Optional<Categorie> findVerrouilleeById(@Param("id") Long id);
}
