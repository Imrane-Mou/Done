package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.RechercheSauvegardee;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DepotRechercheSauvegardee extends JpaRepository<RechercheSauvegardee, Long> {

    Page<RechercheSauvegardee> findByProprietaireId(Long proprietaireId, Pageable pageable);

    boolean existsByProprietaireIdAndNom(Long proprietaireId, String nom);

    /**
     * Recherches susceptibles d'être notifiées pour une annonce du donneur donné :
     * notifications actives sur la recherche <b>et</b> sur le compte, propriétaire
     * différent du donneur.
     */
    @Query("""
            select r from RechercheSauvegardee r join fetch r.proprietaire p
            where r.notificationsActivees = true
              and p.notificationsActivees = true
              and p.id <> :donneurId
            """)
    List<RechercheSauvegardee> findCandidatesPourNotification(@Param("donneurId") Long donneurId);

    /** Recherches à rattraper : notifications actives sur la recherche et le compte. */
    @Query("""
            select r from RechercheSauvegardee r join fetch r.proprietaire p
            where r.notificationsActivees = true and p.notificationsActivees = true
            """)
    List<RechercheSauvegardee> findActivesPourRattrapage();
}
