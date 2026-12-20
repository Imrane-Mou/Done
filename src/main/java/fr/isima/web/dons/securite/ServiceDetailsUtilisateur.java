package fr.isima.web.dons.securite;

import fr.isima.web.dons.depot.DepotUtilisateur;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Chargement d'un compte par pseudo (jeton, Basic, {@code POST /jetons}). */
@Service
@Transactional(readOnly = true)
public class ServiceDetailsUtilisateur implements UserDetailsService {

    private final DepotUtilisateur depot;

    public ServiceDetailsUtilisateur(DepotUtilisateur depot) {
        this.depot = depot;
    }

    @Override
    public UtilisateurAuthentifie loadUserByUsername(String pseudo) {
        return depot.findAvecRolesByPseudo(pseudo)
                .map(UtilisateurAuthentifie::depuis)
                .orElseThrow(() -> new UsernameNotFoundException("Compte inconnu"));
    }
}
