package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.Message;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface DepotMessage extends JpaRepository<Message, Long> {

    @EntityGraph(attributePaths = "auteur")
    Page<Message> findByConversationId(Long conversationId, Pageable pageable);

    long countByConversationId(Long conversationId);

    /** Pour chaque conversation : [id, nombre de messages reçus non lus par le lecteur]. */
    @Query("""
            select m.conversation.id, count(m) from Message m
            where m.conversation.id in :conversationIds and m.auteur.id <> :lecteurId and m.lu = false
            group by m.conversation.id
            """)
    List<Object[]> compterNonLus(@Param("conversationIds") Collection<Long> conversationIds,
                                 @Param("lecteurId") Long lecteurId);

    /** Marque lus, à l'instant donné, les messages reçus (écrits par l'autre participant). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Message m set m.lu = true, m.dateLecture = :maintenant, m.version = m.version + 1
            where m.conversation.id = :conversationId and m.auteur.id <> :lecteurId and m.lu = false
            """)
    int marquerLusPour(@Param("conversationId") Long conversationId, @Param("lecteurId") Long lecteurId,
                       @Param("maintenant") Instant maintenant);
}
