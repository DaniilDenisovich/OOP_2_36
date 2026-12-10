package colonists.model;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

public enum BuildingType {
    ROAD("Дорога", 0, Map.of(
            Resource.WOOD, 1,
            Resource.BRICK, 1
    )),
    SETTLEMENT("Поселение", 1, Map.of(
            Resource.WOOD, 1,
            Resource.BRICK, 1,
            Resource.SHEEP, 1,
            Resource.WHEAT, 1
    )),
    CITY("Город", 2, Map.of(
            Resource.WHEAT, 2,
            Resource.ORE, 3
    ));

    private final String title;
    private final int victoryPoints;
    private final Map<Resource, Integer> cost;

    BuildingType(String title, int victoryPoints, Map<Resource, Integer> rawCost) {
        this.title = title;
        this.victoryPoints = victoryPoints;
        EnumMap<Resource, Integer> map = new EnumMap<>(Resource.class);
        map.putAll(rawCost);
        this.cost = Collections.unmodifiableMap(map);
    }

    public String getTitle() {
        return title;
    }


    public int getVictoryPoints() {
        return victoryPoints;
    }


    public Map<Resource, Integer> getCost() {
        return cost;
    }

    @Override
    public String toString() {
        return title;
    }
}