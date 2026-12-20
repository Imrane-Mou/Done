package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.Utilisateur;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DepotUtilisateur extends JpaRepository<Utilisateur, Long> {

    Optional<Utilisateur> findByPseudo(String pseudo);

    /** Compte et rôles en une requête : chemin de l'authentification, à chaque requête authentifiée. */
    @EntityGraph(attributePaths = "roles")
    Optional<Utilisateur> findAvecRolesByPseudo(String pseudo);

    boolean existsByPseudo(String pseudo);

    boolean existsByEmail(String email);
}
