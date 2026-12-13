package colonists.tournament;

import java.util.Objects;

/**
 * Итоговые показатели одного участника в рамках одной турнирной партии.
 *
 * @param playerId          идентификатор игрока в партии (1..4)
 * @param playerName        отображаемое имя участника
 * @param strategyName      название стратегии бота
 * @param victoryPoints     итоговое количество победных очков
 * @param winner            {@code true}, если этот участник победил в партии
 * @param longestRoadLength длина самой длинной непрерывной дороги игрока на конец партии
 * @param remainingCards    количество карт ресурсов, оставшихся в руке
 */
public record MatchParticipantResult(
        int playerId,
        String playerName,
        String strategyName,
        int victoryPoints,
        boolean winner,
        int longestRoadLength,
        int remainingCards
) {
    public MatchParticipantResult {
        Objects.requireNonNull(playerName, "Имя игрока не может быть null");
        Objects.requireNonNull(strategyName, "Название стратегии не может быть null");
    }
}