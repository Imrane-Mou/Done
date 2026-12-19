package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.BlocageId;
import fr.isima.web.dons.domaine.BlocageUtilisateur;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DepotBlocage extends JpaRepository<BlocageUtilisateur, BlocageId> {

    @EntityGraph(attributePaths = "bloque")
    Page<BlocageUtilisateur> findByIdBloqueurId(Long bloqueurId, Pageable pageable);

    /** Vrai si l'un des deux membres a bloqué l'autre, dans un sens ou dans l'autre. */
    @Query("""
            select case when count(b) > 0 then true else false end from BlocageUtilisateur b
            where (b.id.bloqueurId = :premier and b.id.bloqueId = :second)
               or (b.id.bloqueurId = :second and b.id.bloqueId = :premier)
            """)
    boolean existeEntre(@Param("premier") Long premier, @Param("second") Long second);
}
