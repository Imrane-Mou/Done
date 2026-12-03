package fr.isima.web.dons.depot;

import fr.isima.web.dons.domaine.MotCle;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DepotMotCle extends JpaRepository<MotCle, Long> {

    Optional<MotCle> findByLibelle(String libelle);

    List<MotCle> findByLibelleIn(Collection<String> libelles);

    /** Autocomplétion : libellés commençant par le préfixe (déjà normalisé). */
    List<MotCle> findByLibelleStartingWithOrderByLibelleAsc(String prefixe, Limit limite);

    List<MotCle> findAllByOrderByLibelleAsc(Limit limite);
}
