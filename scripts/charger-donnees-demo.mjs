#!/usr/bin/env node
// Charge un compte de démonstration dans l'API locale (Docker) : catégories, produits en stock,
// recettes et liste de courses. Réservé au développement : le compte est activé directement en
// base via le conteneur PostgreSQL.
//
// Usage :
//   node scripts/charger-donnees-demo.mjs --email moi@exemple.fr \
//     [--prenom Alex] [--nom Martin] [--api http://localhost:8080] [--langue fr]
//
// Le mot de passe du compte est demandé au clavier (saisie masquée), ou lu dans la variable
// d'environnement DEMO_PASSWORD. Il n'est jamais passé en argument : il resterait sinon dans
// l'historique du terminal et serait visible dans la liste des processus.
//
// DB_USER et DB_NAME sont lus dans le fichier .env du projet.

import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';

const args = Object.fromEntries(
  process.argv.slice(2).reduce((paires, valeur, index, tableau) => {
    if (valeur.startsWith('--')) paires.push([valeur.slice(2), tableau[index + 1]]);
    return paires;
  }, [])
);

const API = args.api ?? 'http://localhost:8080';
const EMAIL = args.email;
const LANGUE = args.langue ?? 'fr';
if (args.password !== undefined) {
  console.error(
    "--password n'est plus accepté (il resterait dans l'historique du terminal) : le mot de passe" +
      ' est demandé au clavier, ou lu dans DEMO_PASSWORD.'
  );
  process.exit(1);
}
if (!EMAIL) {
  console.error('Paramètre requis : --email');
  process.exit(1);
}

/** Lit une saisie au clavier sans l'afficher. */
function demanderMotDePasse(question) {
  return new Promise((resolve, reject) => {
    if (!process.stdin.isTTY) {
      console.error('Pas de terminal interactif : renseignez la variable DEMO_PASSWORD.');
      process.exit(1);
    }
    process.stdout.write(question);
    process.stdin.setRawMode(true);
    process.stdin.resume();
    process.stdin.setEncoding('utf8');
    let saisie = '';
    const terminer = () => {
      process.stdin.setRawMode(false);
      process.stdin.pause();
      process.stdin.removeListener('data', surTouche);
      process.stdout.write('\n');
    };
    const surTouche = (touches) => {
      for (const touche of touches) {
        if (touche === '\r' || touche === '\n') {
          terminer();
          resolve(saisie);
          return;
        }
        if (touche === '\u0003') {
          terminer();
          reject(new Error('Saisie annulée'));
          return;
        }
        if (touche === '\u007f' || touche === '\b') {
          saisie = saisie.slice(0, -1);
        } else {
          saisie += touche;
        }
      }
    };
    process.stdin.on('data', surTouche);
  });
}

const MOT_DE_PASSE = process.env.DEMO_PASSWORD || (await demanderMotDePasse('Mot de passe du compte : '));
if (!MOT_DE_PASSE) {
  console.error('Mot de passe requis');
  process.exit(1);
}

const env = Object.fromEntries(
  readFileSync(new URL('../.env', import.meta.url), 'utf8')
    .split(/\r?\n/)
    .filter((ligne) => /^[A-Z_]+=/.test(ligne))
    .map((ligne) => [ligne.slice(0, ligne.indexOf('=')), ligne.slice(ligne.indexOf('=') + 1)])
);

let jeton = null;

async function appel(methode, chemin, corps) {
  const reponse = await fetch(API + chemin, {
    method: methode,
    headers: {
      'Content-Type': 'application/json',
      'Accept-Language': LANGUE,
      ...(jeton ? { Authorization: `Bearer ${jeton}` } : {}),
    },
    body: corps === undefined ? undefined : JSON.stringify(corps),
  });
  const texte = await reponse.text();
  if (!reponse.ok) throw new Error(`${methode} ${chemin} -> ${reponse.status} ${texte}`);
  return texte ? JSON.parse(texte) : null;
}

function enJours(nombre) {
  const date = new Date();
  date.setDate(date.getDate() + nombre);
  return date.toISOString().slice(0, 10);
}

// 1. Compte activé
await appel('POST', '/api/auth/register', {
  email: EMAIL,
  password: MOT_DE_PASSE,
  firstName: args.prenom ?? 'Alexandre',
  lastName: args.nom ?? 'Demo',
});
execFileSync('docker', [
  'exec', 'stock-api-db', 'psql', '-U', env.DB_USER, '-d', env.DB_NAME, '-c',
  `UPDATE users SET is_active = true, email_confirmed_at = now() WHERE email = '${EMAIL.replace(/'/g, "''")}'`,
]);
jeton = (await appel('POST', '/api/auth/login', { email: EMAIL, password: MOT_DE_PASSE, rememberMe: true }))
  .accessToken;

// 2. Référentiel des unités
const unites = {};
for (const type of await appel('GET', '/api/quantity-types')) {
  for (const unite of await appel('GET', `/api/quantity-types/${type.id}/units`)) {
    unites[unite.code] = { uniteId: unite.id, typeId: type.id };
  }
}

// 3. Catégories
const categories = {};
for (const [nom, couleur] of [
  ['Frais', '#277DA1'],
  ['Fruits et légumes', '#52B788'],
  ['Épicerie', '#F4A261'],
  ['Surgelés', '#4D908E'],
]) {
  categories[nom] = (await appel('POST', '/api/categories', { name: nom, color: couleur })).id;
}

// 4. Produits et stock (unité de base, quantité, seuil bas, expiration dans N jours)
const produits = {};
const stock = [
  ['Lait demi-écrémé', 'Frais', 'L', 1.5, 1, 5],
  ['Œufs', 'Frais', 'unit', 4, 6, 10],
  ['Beurre', 'Frais', 'g', 250, 100, 20],
  ['Emmental râpé', 'Frais', 'g', 80, 100, 2],
  ['Yaourts nature', 'Frais', 'unit', 4, 2, 1],
  ['Tomates', 'Fruits et légumes', 'kg', 0.8, 0.5, 4],
  ['Pommes', 'Fruits et légumes', 'unit', 6, 3, 12],
  ['Salade', 'Fruits et légumes', 'unit', 1, null, 2],
  ['Farine', 'Épicerie', 'kg', 1, 0.5, null],
  ['Sucre', 'Épicerie', 'kg', 0.3, 0.5, null],
  ['Pâtes', 'Épicerie', 'g', 500, 250, null],
  ['Huile d’olive', 'Épicerie', 'cL', 50, 20, null],
  ['Petits pois', 'Surgelés', 'g', 400, null, 90],
];
for (const [nom, categorie, code, quantite, seuil, jours] of stock) {
  const produit = await appel('POST', '/api/products', {
    name: nom,
    categoryId: categories[categorie],
    quantityTypeId: unites[code].typeId,
    baseUnitId: unites[code].uniteId,
  });
  produits[nom] = { id: produit.id, code };
  await appel('POST', '/api/stock-items', {
    productId: produit.id,
    quantity: quantite,
    lowThreshold: seuil ?? undefined,
    expirationDate: jours === null ? undefined : enJours(jours),
  });
}

// 5. Recettes
const ingredient = (nom, quantite, code) => ({
  productId: produits[nom].id,
  quantity: quantite,
  unitId: unites[code ?? produits[nom].code].uniteId,
});
for (const [nom, ingredients] of [
  ['Crêpes', [ingredient('Farine', 250, 'g'), ingredient('Œufs', 3), ingredient('Lait demi-écrémé', 50, 'cL'), ingredient('Sucre', 30, 'g'), ingredient('Beurre', 50)]],
  ['Omelette au fromage', [ingredient('Œufs', 3), ingredient('Emmental râpé', 50), ingredient('Beurre', 10)]],
  ['Salade de tomates', [ingredient('Tomates', 0.4), ingredient('Salade', 1), ingredient('Huile d’olive', 3)]],
  ['Pâtes aux petits pois', [ingredient('Pâtes', 250), ingredient('Petits pois', 200), ingredient('Emmental râpé', 40)]],
]) {
  await appel('POST', '/api/recipes', { name: nom, ingredients });
}

// 6. Liste de courses : produits sous leur seuil bas (ajoutés automatiquement) + un ajout manuel
await appel('POST', '/api/shopping-list/check-thresholds');
await appel('POST', '/api/shopping-list/items', { productId: produits['Pommes'].id });
const articles = (await appel('GET', '/api/shopping-list')).flatMap((groupe) => groupe.items);

console.log(
  `Compte ${EMAIL} prêt : ${Object.keys(categories).length} catégories, ${stock.length} produits, 4 recettes, ` +
    `${articles.length} articles de courses.`
);
