package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.ContenuPhoto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/** Octets des photos ; leurs métadonnées sont gérées par l'agrégat {@code Annonce}. */
public interface DepotPhoto extends JpaRepository<ContenuPhoto, Long> {

    /** Métadonnées d'une photo <b>de cette annonce</b> (une photo d'une autre annonce est introuvable). */
    @Query("""
            select new fr.isima.web.dons.depot.VersionPhoto(p.id, p.version, p.format, p.taille, p.dateAjout,
                                                            a.statut, a.donneur.id)
            from Annonce a join a.photos p
            where a.id = :annonceId and p.id = :photoId
            """)
    Optional<VersionPhoto> findVersion(@Param("annonceId") Long annonceId, @Param("photoId") Long photoId);

    @Query("select c.octets from ContenuPhoto c where c.photoId = :photoId")
    Optional<byte[]> findOctets(@Param("photoId") Long photoId);
}
