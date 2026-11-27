package fr.isima.web.dons.service;

import fr.isima.web.dons.depot.DepotUtilisateur;
import fr.isima.web.dons.domaine.Utilisateur;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

@Service
@Transactional(readOnly = true)
public class ServiceUtilisateur {

    /** {@code moi} désigne l'appelant dans les URL ({@code /annonces?donneur=moi}). */
    static final Set<String> PSEUDOS_RESERVES = Set.of("moi");

    private final DepotUtilisateur depot;
    private final PasswordEncoder encodeur;

    public ServiceUtilisateur(DepotUtilisateur depot, PasswordEncoder encodeur) {
        this.depot = depot;
        this.encodeur = encodeur;
    }

    @Transactional
    public Utilisateur inscrire(String pseudo, String email, String motDePasse, String nomAffichage) {
        if (PSEUDOS_RESERVES.contains(pseudo) || depot.existsByPseudo(pseudo)) {
            throw new DoublonException("pseudo", "Le pseudo « " + pseudo + " » est déjà utilisé");
        }
        String emailNormalise = Utilisateur.normaliserEmail(email);
        if (depot.existsByEmail(emailNormalise)) {
            throw new DoublonException("email", "Cette adresse électronique est déjà associée à un compte");
        }
        return depot.save(new Utilisateur(pseudo, emailNormalise, encodeur.encode(motDePasse), nomAffichage));
    }

    public Utilisateur parPseudo(String pseudo) {
        return depot.findByPseudo(pseudo)
                .orElseThrow(() -> RessourceIntrouvableException.de("Utilisateur", pseudo));
    }

    public Utilisateur parId(Long id) {
        return depot.findById(id)
                .orElseThrow(() -> RessourceIntrouvableException.de("Utilisateur", id));
    }
}
