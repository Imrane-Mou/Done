/* Bascule clair / sombre. Sans choix enregistré, le thème suit le système (CSS seul) ;
   dès que la personne clique, son choix est gardé dans le navigateur (localStorage).
   Chargé dans <head> pour appliquer le thème avant le premier affichage (pas de flash). */
(function () {
    var racine = document.documentElement;
    var CLE = "theme";

    try {
        var choix = localStorage.getItem(CLE);
        if (choix === "light" || choix === "dark") {
            racine.setAttribute("data-theme", choix);
        }
    } catch (e) { /* stockage indisponible : on suit le système */ }

    function themeActuel() {
        return racine.getAttribute("data-theme")
            || (window.matchMedia("(prefers-color-scheme: dark)").matches ? "dark" : "light");
    }

    document.addEventListener("DOMContentLoaded", function () {
        var bouton = document.getElementById("bascule-theme");
        if (!bouton) { return; }

        function afficher() {
            bouton.textContent = themeActuel() === "dark" ? "Mode clair" : "Mode sombre";
        }
        bouton.hidden = false;
        afficher();
        bouton.addEventListener("click", function () {
            var suivant = themeActuel() === "dark" ? "light" : "dark";
            racine.setAttribute("data-theme", suivant);
            try { localStorage.setItem(CLE, suivant); } catch (e) { /* ignoré */ }
            afficher();
        });
    });
})();
