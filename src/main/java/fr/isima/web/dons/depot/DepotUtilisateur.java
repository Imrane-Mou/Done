package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.Utilisateur;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DepotUtilisateur extends JpaRepository<Utilisateur, Long> {

    Optional<Utilisateur> findByPseudo(String pseudo);

    boolean existsByPseudo(String pseudo);

    boolean existsByEmail(String email);
}
