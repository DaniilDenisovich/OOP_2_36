package colonists.cli;

import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.model.Player;
import colonists.model.Resource;

import java.util.EnumMap;
import java.util.Map;
import java.util.Scanner;

/**
 * Консольный контроллер для управления игроком человеком.
 */
public class ConsolePlayerController implements GameController {

    private final Scanner scanner;

    public ConsolePlayerController(Scanner scanner) {
        this.scanner = scanner;
    }

    @Override
    public Move chooseMove(GameState state, Player player) {
        int playerId = player.getId();
        System.out.println("\n--- Ход игрока #" + playerId + " (" + player.getName()
                + ") | Фаза: " + state.getPhase() + " | Рука: " + player.getHand() + " ---");

        return switch (state.getPhase()) {
            case INITIAL_SETUP -> {
                System.out.print("Введите ID узла для поселения и ID ребра для дороги (например: 0 0): ");
                int vertexId = readInt();
                int edgeId = readInt();
                yield new Move.SetupSettlementAndRoad(playerId, vertexId, edgeId);
            }
            case ROLL_DICE -> {
                System.out.print("Нажмите Enter для броска кубиков...");
                scanner.nextLine();
                yield new Move.RollDice(playerId);
            }
            case DISCARD_ON_SEVEN -> {
                int count = player.getTotalCards() / 2;
                System.out.println("Выпала 7! Нужно сбросить карт: " + count);
                Map<Resource, Integer> toDiscard = new EnumMap<>(Resource.class);
                int left = count;
                while (left > 0) {
                    System.out.print("Ресурс (WOOD/BRICK/SHEEP/WHEAT/ORE) и количество (осталось " + left + "): ");
                    Resource res = Resource.valueOf(scanner.next().trim().toUpperCase());
                    int amt = readInt();
                    toDiscard.put(res, toDiscard.getOrDefault(res, 0) + amt);
                    left -= amt;
                }
                scanner.nextLine();
                yield new Move.DiscardCards(playerId, toDiscard);
            }
            case MOVE_ROBBER -> {
                System.out.print("Введите ID гекса для разбойника и ID жертвы (или 0 если без грабежа): ");
                int hexId = readInt();
                int victimRaw = readInt();
                Integer victimId = victimRaw > 0 ? victimRaw : null;
                yield new Move.MoveRobber(playerId, hexId, victimId);
            }
            case MAIN_ACTIONS -> {
                System.out.println("Команды: road <edgeId> | settlement <vertexId> | city <vertexId> | "
                        + "trade <GIVE> <RECEIVE> | end");
                System.out.print("> ");
                String line = scanner.nextLine().trim();
                String[] parts = line.split("\\s+");
                String cmd = parts[0].toLowerCase();

                yield switch (cmd) {
                    case "road" -> new Move.BuildRoad(playerId, Integer.parseInt(parts[1]));
                    case "settlement" -> new Move.BuildSettlement(playerId, Integer.parseInt(parts[1]));
                    case "city" -> new Move.BuildCity(playerId, Integer.parseInt(parts[1]));
                    case "trade" -> new Move.TradeWithBankOrPort(
                            playerId,
                            Resource.valueOf(parts[1].toUpperCase()),
                            Resource.valueOf(parts[2].toUpperCase())
                    );
                    case "end" -> new Move.EndTurn(playerId);
                    default -> throw new IllegalArgumentException("Неизвестная команда: " + line);
                };
            }
            case FINISHED -> new Move.EndTurn(playerId);
        };
    }

    private int readInt() {
        int value = scanner.nextInt();
        scanner.nextLine();
        return value;
    }
}