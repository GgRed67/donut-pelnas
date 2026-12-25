# Donut Pelnas (Fabric, Minecraft 26.3)

Ekrane rodo, kiek šiandien DonutSMP gavai, praradai ir koks balansas (gauta - prarasta).
Skaičiuoja iš mokėjimų žinučių chate. Nieko į serverį nesiunčia.

## 1. Pasidaryk .jar (vieną kartą, apie 5-10 min.)
1. Susikurk nemokamą paskyrą github.com ir naują repozitoriją (New repository).
2. Išskleisk zip. Repozitorijoje spausk "uploading an existing file" ir nutempk VISKĄ iš
   aplanko `donut-pelnas` (ne patį aplanką). Spausk "Commit changes".
3. Patikrink, ar repozitorijoje yra `.github/workflows/build.yml`. Jei nėra (Mac slepia
   tokius aplankus): Add file -> Create new file, pavadinimas `.github/workflows/build.yml`,
   įklijuok to failo turinį ir išsaugok. (Mac aplanke paslėptus failus parodo Cmd+Shift+taškas.)
4. Atsidaryk skiltį "Actions", palauk žalios varnelės, atidaryk tą paleidimą ir
   apačioje atsisiųsk `donut-pelnas-mod`. Išskleidęs rasi `donut-pelnas-1.0.0.jar`.

Jei vietoj varnelės raudonas kryžiukas, atsiųsk man klaidos tekstą.

## 2. Įdėk į Lunar Client
Pasirink versiją 26.3 su Fabric, atsidaryk "Mods" skiltį ir įdėk .jar failą.

## Komandos
| Komanda | Ką daro |
|---|---|
| /pelnas | parodo šios dienos skaičius |
| /pelnas istorija | paskutinės 7 dienos |
| /pelnas hud | įjungia / išjungia lentelę |
| /pelnas kampas | perkelia lentelę į kitą ekrano kampą |
| /pelnas reset | išvalo šią dieną |
| /pelnas pridek 2M | ranka prideda prie "gauta" |
| /pelnas atimk 500K | ranka prideda prie "prarasta" |

## Ką skaičiuoja
- `Steve paid you $ 7.4M`
- `You were paid $ 60K by Steve`
- `You were paid $ 4.8M while you were away` (įskaitoma tą dieną, kai pamatai žinutę)
- `You paid Steve $ 6M (+$ 120K tax)` (mokestis irgi laikomas praradimu)

Pardavimai (/sell, /ah, orders) ir pirkimai neskaičiuojami. Sumos tokio tikslumo, kokį
rodo chatas (pvz. 7.4M yra suapvalinta). Nauja diena prasideda vidurnaktį pagal tavo kompiuterį.
