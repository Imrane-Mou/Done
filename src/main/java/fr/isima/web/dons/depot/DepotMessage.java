package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.Message;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DepotMessage extends JpaRepository<Message, Long> {

    @EntityGraph(attributePaths = "auteur")
    Page<Message> findByConversationId(Long conversationId, Pageable pageable);

    long countByConversationId(Long conversationId);

    /** Marque lus les messages reçus (écrits par l'autre participant). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Message m set m.lu = true, m.version = m.version + 1
            where m.conversation.id = :conversationId and m.auteur.id <> :lecteurId and m.lu = false
            """)
    int marquerLusPour(@Param("conversationId") Long conversationId, @Param("lecteurId") Long lecteurId);
}
