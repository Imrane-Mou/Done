package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.Conversation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface DepotConversation extends JpaRepository<Conversation, Long> {

    @EntityGraph(attributePaths = {"annonce", "lot", "initiateur", "destinataire"})
    Optional<Conversation> findAvecParticipantsById(Long id);

    Optional<Conversation> findByAnnonceIdAndInitiateurId(Long annonceId, Long initiateurId);

    Optional<Conversation> findByLotIdAndInitiateurId(Long lotId, Long initiateurId);

    /** Conversations dont l'utilisateur est participant, filtrables par sujet (null = pas de filtre). */
    @EntityGraph(attributePaths = {"annonce", "lot", "initiateur", "destinataire"})
    @Query("""
            select c from Conversation c
            where (c.initiateur.id = :utilisateurId or c.destinataire.id = :utilisateurId)
              and (:annonceId is null or c.annonce.id = :annonceId)
              and (:lotId is null or c.lot.id = :lotId)
            """)
    Page<Conversation> findParticipant(@Param("utilisateurId") Long utilisateurId,
                                       @Param("annonceId") Long annonceId,
                                       @Param("lotId") Long lotId,
                                       Pageable pageable);
}
