package colonists.test;

import colonists.model.Bank;
import colonists.model.Board;
import colonists.model.BoardFactory;
import colonists.model.BuildingType;
import colonists.model.Edge;
import colonists.model.Hex;
import colonists.model.Player;
import colonists.model.PortType;
import colonists.model.Resource;
import colonists.model.Vertex;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoardAndModelTest {

    @Test
    void standardBoardHas19Hexes54VerticesAnd72Edges() {
        Board board = new BoardFactory().createStandardBoard(new Random(123L));

        assertEquals(19, board.getHexes().size());
        assertEquals(54, board.getVertices().size());
        assertEquals(72, board.getEdges().size());

        Hex robberHex = board.getHex(board.getRobberHexId());
        assertTrue(robberHex.isDesert(), "На старте разбойник должен стоять на пустыне");
    }

    @Test
    void boardGenerationIsDeterministicForSameSeed() {
        Board first = new BoardFactory().createStandardBoard(new Random(777L));
        Board second = new BoardFactory().createStandardBoard(new Random(777L));

        for (int hexId = 0; hexId < 19; hexId++) {
            Hex h1 = first.getHex(hexId);
            Hex h2 = second.getHex(hexId);
            assertEquals(h1.getResource(), h2.getResource());
            assertEquals(h1.getNumberToken(), h2.getNumberToken());
            assertEquals(h1.getVertexIds(), h2.getVertexIds());
        }
        assertEquals(first.getRobberHexId(), second.getRobberHexId());
    }

    @Test
    void differentSeedsProduceDifferentBoards() {
        Board b1 = new BoardFactory().createStandardBoard(new Random(1L));
        Board b2 = new BoardFactory().createStandardBoard(new Random(2L));

        boolean anyDifference = false;
        for (int i = 0; i < 19; i++) {
            if (b1.getHex(i).getResource() != b2.getHex(i).getResource()
                    || b1.getHex(i).getNumberToken() != b2.getHex(i).getNumberToken()) {
                anyDifference = true;
                break;
            }
        }
        assertTrue(anyDifference, "Разные seed должны давать разную раскладку поля");
    }

    @Test
    void graphAdjacencyIsSymmetricAndConnected() {
        Board board = new BoardFactory().createStandardBoard(new Random(42L));

        for (Vertex v : board.getVertices().values()) {
            assertFalse(board.getAdjacentVertexIds(v.getId()).isEmpty());
            assertFalse(board.getIncidentEdgeIds(v.getId()).isEmpty());
            for (int neighborId : board.getAdjacentVertexIds(v.getId())) {
                assertTrue(board.getAdjacentVertexIds(neighborId).contains(v.getId()),
                        "Смежность неориентированного графа должна быть симметричной");
            }
        }
    }

    @Test
    void edgeHelperMethodsWorkAndRejectInvalidVertex() {
        Edge edge = new Edge(10, 3, 7);
        assertEquals(7, edge.getOtherVertex(3));
        assertEquals(3, edge.getOtherVertex(7));
        assertTrue(edge.connects(3));
        assertFalse(edge.connects(99));
        assertThrows(IllegalArgumentException.class, () -> edge.getOtherVertex(99));
    }

    @Test
    void vertexRejectsRoadBuildingOnVertex() {
        Vertex vertex = new Vertex(0, PortType.GENERIC_3_TO_1);
        assertThrows(IllegalArgumentException.class, () -> vertex.placeBuilding(1, BuildingType.ROAD));
    }

    @Test
    void playerHandChecksAffordabilityAndEncapsulatesHandMap() {
        Player player = new Player(1, "Алиса");
        player.addResource(Resource.WOOD, 2);
        player.addResource(Resource.BRICK, 1);

        assertEquals(3, player.getTotalCards());
        assertTrue(player.canAfford(BuildingType.ROAD.getCost()));
        assertFalse(player.canAfford(BuildingType.SETTLEMENT.getCost()));

        Map<Resource, Integer> handCopy = player.getHand();
        assertThrows(UnsupportedOperationException.class, () -> handCopy.put(Resource.ORE, 5));

        player.payCost(BuildingType.ROAD.getCost());
        assertEquals(1, player.getResourceCount(Resource.WOOD));
        assertEquals(0, player.getResourceCount(Resource.BRICK));
        assertThrows(IllegalStateException.class, () -> player.removeResource(Resource.BRICK, 1));
    }

    @Test
    void bankDrawsOnlyAvailableCardsWithoutGoingNegative() {
        Bank bank = new Bank(1);
        assertEquals(1, bank.draw(Resource.ORE, 3));
        assertEquals(0, bank.getCount(Resource.ORE));
        assertEquals(0, bank.draw(Resource.ORE, 2));

        bank.deposit(Resource.ORE, 2);
        assertEquals(2, bank.getCount(Resource.ORE));
        assertNotEquals(19, bank.getCount(Resource.ORE));
    }
}