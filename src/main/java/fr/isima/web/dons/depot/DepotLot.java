package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.domaine.StatutLot;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.Optional;

public interface DepotLot extends JpaRepository<Lot, Long> {

    @EntityGraph(attributePaths = "donneur")
    Optional<Lot> findAvecDonneurById(Long id);

    @EntityGraph(attributePaths = "donneur")
    Page<Lot> findByStatutIn(Collection<StatutLot> statuts, Pageable pageable);

    @EntityGraph(attributePaths = "donneur")
    Page<Lot> findByDonneurPseudoAndStatutIn(String pseudo, Collection<StatutLot> statuts, Pageable pageable);

    @EntityGraph(attributePaths = "donneur")
    Page<Lot> findByDonneurId(Long donneurId, Pageable pageable);
}
