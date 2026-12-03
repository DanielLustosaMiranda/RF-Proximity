# Diagrama de Radiação RF e Mapeamento Polar no Smartphone

## 1. O que é o Diagrama de Radiação de um Roteador Wi-Fi?

O diagrama de radiação descreve como a potência eletromagnética irradiada por uma antena se distribui no espaço em função dos ângulos de **azimute** (plano horizontal) e **elevação** (plano vertical).

Um roteador doméstico típico utiliza antenas dipolo de meia onda ($\lambda/2$) orientadas verticalmente:

```text
Plano Vertical (Elevação - formato toroidal "rosquinha"):
              (Nulo acima da ponta da antena)
                        |
                . - ~ ~ ~ ~ ~ - .
            . '       .-.         ' .
          /          |   |            \    <-- Máxima radiação horizontal
         |           |ANT|             |       (perpendicular à haste)
          \          |   |            /
            ' .       '-'         . '
                ' - _ _ _ _ _ - '
                        |
              (Nulo abaixo da antena)

Plano Horizontal (Azimute - omnidirecional ideal):
                  N (0°)
               . - ~ ~ - .
            .'             '.
   O (270°) |     (ANT)     | L (90°)
            '.             .'
               ' - _ _ - '
                  S (180°)
```

### Atenuação com a Distância (Modelo Log-Distância / Friis)

Em espaço livre, a perda de propagação (FSPL) cresce com a distância $d$ (metros) e com a frequência $f$ (MHz):

$$\text{FSPL (dB)} = 20 \log_{10}(d) + 20 \log_{10}(f) - 27{,}55$$

Em ambientes internos, somam-se reflexões (multipercurso) e atenuação por paredes/obstáculos:

$$\text{RSSI}(d) \approx \text{RSSI}(d_0) - 10 \cdot n \cdot \log_{10}\left(\frac{d}{d_0}\right) + X_\sigma$$

onde $n$ tipicamente varia de `2.0` (linha de visada) a `3.5–4.5` (paredes e concreto). Por isso, sinais de `5 GHz` e `6 GHz` atenuam mais rápido através de obstáculos do que `2.4 GHz`, sendo muito úteis para localizar um AP em curta distância.

---

## 2. Limitação Física de um Smartphone Comum

Um smartphone Android comum possui apenas acesso de alto nível ao **RSSI escalar (dBm)** reportado pelo driver Wi-Fi — a API pública do Android **não expõe**:
- Fase bruta I/Q entre múltiplas antenas para cálculo interferométrico de **Ângulo de Chegada (AoA)**;
- O padrão de ganho 3D anecoico da antena do transmissor remoto a partir de um único ponto estático.

Portanto, parado em um único ponto e sem girar o aparelho, **não existe informação direcional instantânea** no valor de RSSI.

---

## 3. Como Funciona o Diagrama Polar RF (360°) no Aplicativo

Para extrair informação direcional prática durante a busca de um roteador ou ponto de acesso, o aplicativo combina:

1. **Sensor de Orientação (`AzimuthSensorMonitor`)**: lê `Sensor.TYPE_ROTATION_VECTOR` (fusão de giroscópio, acelerômetro e magnetômetro) com filtragem circular EMA para obter o azimute (`0°–359°`).
2. **Amostragem em 36 Setores (`10°` por setor)**: cada leitura de RSSI é registrada no setor angular correspondente em `polarBinsDbm`.
3. **Efeito de Sombreamento Corporal (*Body Shadowing*)**:
   - Quando você segura o celular à frente do corpo e gira `360°` lentamente no próprio eixo, o corpo humano (rico em água, com forte absorção em `2.4 GHz` e `5 GHz`) atenua o sinal vindo pelas costas em cerca de `4 dB` a `12 dB`.
   - O lóbulo desenhado no componente `RfPolarDiagramCard` tende a **expandir para fora** na direção em que o aparelho está desobstruído (apontando para o AP) e **retrair** quando o corpo fica entre o celular e o roteador.

### Leitura Visual do Gráfico Polar
- **Centro do círculo**: `-95 dBm` (sinal muito fraco / ruído).
- **Borda externa**: `-30 dBm` (sinal muito forte / imediato).
- **Círculo tracejado âmbar**: limiar atual configurado para disparo do bip (`thresholdDbm`).
- **Polígono azul**: envoltória medida ao longo dos setores visitados.
- **Ponto verde**: setor de maior intensidade medida até o momento (direção provável da fonte).
- **Ponteiro turquesa**: direção instantânea para a qual o telefone aponta agora.
- Use o botão **Limpar** sempre que mudar de cômodo para iniciar uma nova varredura polar limpa.
