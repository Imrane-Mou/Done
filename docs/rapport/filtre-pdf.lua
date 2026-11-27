-- Filtre pandoc pour le PDF du rapport.
--
-- Les schémas de RAPPORT.md sont écrits en Mermaid, rendu tel quel par GitLab.
-- Pour le PDF, chaque bloc ```mermaid``` est remplacé par son équivalent TikZ,
-- désigné par un commentaire Mermaid en tête du bloc :
--
--   %% tikz: docs/rapport/diagrammes/architecture.tex | Légende de la figure | 0.9
--
-- (le dernier champ, facultatif, est la largeur relative à \linewidth).
-- Le source TikZ est recopié dans le document (pandoc compile dans un répertoire
-- temporaire : un \input relatif n'y trouverait pas le fichier).

local function lire(chemin)
  local fichier = io.open(chemin, "r")
  if not fichier then
    error("filtre-pdf.lua : schéma introuvable : " .. chemin)
  end
  local contenu = fichier:read("a")
  fichier:close()
  return contenu
end

function CodeBlock(bloc)
  if not bloc.classes:includes("mermaid") then
    return nil
  end
  -- Troisième champ facultatif : largeur en fraction de \linewidth (défaut 1).
  local ligne = bloc.text:match("%%%%%s*tikz:([^\n]+)")
  if not ligne then
    return nil
  end
  local champs = {}
  for champ in (ligne .. "|"):gmatch("%s*([^|]-)%s*|") do
    table.insert(champs, champ)
  end
  local chemin, legende, largeur = champs[1], champs[2] or "", champs[3] or "1"
  return pandoc.RawBlock("latex",
    "\\begin{figure}[H]\n\\centering\n\\resizebox{" .. largeur .. "\\linewidth}{!}{%\n"
    .. lire(chemin)
    .. "}\n\\caption{" .. legende .. "}\n\\end{figure}")
end
