package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.Signalement;
import fr.isima.web.dons.domaine.StatutSignalement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DepotSignalement extends JpaRepository<Signalement, Long> {

    @EntityGraph(attributePaths = {"auteur", "annonce", "utilisateurSignale", "administrateurTraitant"})
    Page<Signalement> findByStatut(StatutSignalement statut, Pageable pageable);

    @EntityGraph(attributePaths = {"auteur", "annonce", "utilisateurSignale", "administrateurTraitant"})
    Page<Signalement> findAllBy(Pageable pageable);

    @EntityGraph(attributePaths = {"auteur", "annonce", "utilisateurSignale", "administrateurTraitant"})
    Optional<Signalement> findAvecDetailsById(Long id);

    boolean existsByAuteurIdAndAnnonceIdAndStatut(Long auteurId, Long annonceId, StatutSignalement statut);

    boolean existsByAuteurIdAndUtilisateurSignaleIdAndStatut(Long auteurId, Long utilisateurSignaleId,
                                                             StatutSignalement statut);

    long countByStatut(StatutSignalement statut);
}
