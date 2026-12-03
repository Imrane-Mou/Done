package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DepotNotification extends JpaRepository<Notification, Long> {

    @EntityGraph(attributePaths = {"annonce", "recherche", "conversation"})
    Page<Notification> findByDestinataireId(Long destinataireId, Pageable pageable);

    @EntityGraph(attributePaths = {"annonce", "recherche", "conversation"})
    Page<Notification> findByDestinataireIdAndLue(Long destinataireId, boolean lue, Pageable pageable);

    long countByDestinataireIdAndLueFalse(Long destinataireId);

    boolean existsByDestinataireIdAndRechercheIdAndAnnonceId(Long destinataireId, Long rechercheId, Long annonceId);

    /** Une notification de message encore non lue existe déjà pour cette conversation. */
    boolean existsByDestinataireIdAndConversationIdAndLueFalse(Long destinataireId, Long conversationId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Notification n set n.lue = true, n.version = n.version + 1 where n.destinataire.id = :destinataireId and n.lue = false")
    int marquerToutesLues(@Param("destinataireId") Long destinataireId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Notification n where n.destinataire.id = :destinataireId")
    int supprimerToutes(@Param("destinataireId") Long destinataireId);
}
