package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.Favori;
import fr.isima.web.dons.domaine.FavoriId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Set;

public interface DepotFavori extends JpaRepository<Favori, FavoriId> {

    @EntityGraph(attributePaths = {"annonce", "annonce.donneur"})
    Page<Favori> findByIdUtilisateurId(Long utilisateurId, Pageable pageable);

    /** Parmi les annonces données, celles que l'utilisateur a mises en favori (une seule requête par page). */
    @Query("select f.id.annonceId from Favori f where f.id.utilisateurId = :utilisateurId and f.id.annonceId in :annonceIds")
    Set<Long> findAnnonceIdsEnFavori(@Param("utilisateurId") Long utilisateurId,
                                     @Param("annonceIds") Collection<Long> annonceIds);
}
