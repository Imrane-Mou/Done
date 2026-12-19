package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.Avis;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DepotAvis extends JpaRepository<Avis, Long> {

    @EntityGraph(attributePaths = {"auteur", "annonce"})
    Page<Avis> findByDestinataireId(Long destinataireId, Pageable pageable);

    @EntityGraph(attributePaths = {"auteur", "destinataire"})
    List<Avis> findByAnnonceIdOrderByDateCreation(Long annonceId);

    boolean existsByAnnonceIdAndAuteurId(Long annonceId, Long auteurId);

    @Query("""
            select new fr.isima.web.dons.depot.BilanAvis(avg(a.note), count(a))
            from Avis a where a.destinataire.id = :destinataireId
            """)
    BilanAvis bilan(@Param("destinataireId") Long destinataireId);
}
