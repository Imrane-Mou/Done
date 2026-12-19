package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.StatutAnnonce;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DepotAnnonce extends JpaRepository<Annonce, Long>, JpaSpecificationExecutor<Annonce> {

    /** Validateurs d'une annonce (requête sur la clé primaire, sans entité ; jointure sur la seule catégorie). */
    @Query("""
            select new fr.isima.web.dons.depot.VersionAnnonce(a.id, a.version, a.dateModification, a.statut,
                a.donneur.id, a.categorie.version)
            from Annonce a where a.id = :id
            """)
    Optional<VersionAnnonce> findVersionById(@Param("id") Long id);

    /** Détail d'une annonce : donneur, mots-clés et lot chargés en une requête. */
    @EntityGraph(attributePaths = {"donneur", "motsCles", "lot"})
    Optional<Annonce> findAvecDetailsById(Long id);

    /**
     * Recherche paginée : le donneur (ManyToOne) est joint ; les mots-clés sont
     * chargés par lots ({@code default_batch_fetch_size}) pour ne pas paginer en mémoire.
     */
    @Override
    @EntityGraph(attributePaths = "donneur")
    Page<Annonce> findAll(Specification<Annonce> specification, Pageable pageable);

    @EntityGraph(attributePaths = "donneur")
    List<Annonce> findByLotIdOrderByIdAsc(Long lotId);

    /** Zones distinctes des annonces visibles, avec leur nombre d'annonces. */
    @Query("""
            select new fr.isima.web.dons.depot.ZoneUtilisee(a.zone.departement, a.zone.codePostal, a.zone.ville, count(a))
            from Annonce a
            where a.statut in (fr.isima.web.dons.domaine.StatutAnnonce.PUBLIEE, fr.isima.web.dons.domaine.StatutAnnonce.RESERVEE)
              and (:departement is null or a.zone.departement = :departement)
            group by a.zone.departement, a.zone.codePostal, a.zone.ville
            order by a.zone.departement, a.zone.codePostal, a.zone.ville
            """)
    List<ZoneUtilisee> findZonesUtilisees(@Param("departement") String departement);

    /** Annonces du donneur pouvant rejoindre un lot : hors lot, ni données ni retirées. */
    List<Annonce> findByDonneurIdAndLotIsNullAndStatutInOrderByTitreAsc(Long donneurId,
                                                                        Collection<StatutAnnonce> statuts);
}
