package shortestpathdemo;

import java.io.*;
import java.util.*;

/**
 * ShortestPathDemo
 *
 * Usage (with overrides):
 *   javac ShortestPathDemo.java
 *   java ShortestPathDemo data/dammam_1000.csv 0 250
 *     ^ CSV path                        ^source ^optional target (to print a path)
 *
 * CSV format (with header):
 *   u,v,weight
 *   0,1,12.34
 *   1,2,5.67
 *   ...
 */
public class ShortestPathDemo {

    /* ------------------------------ Data model ------------------------------ */

    static class Edge {
        final int to;
        final double w;
        Edge(int t, double w) { this.to = t; this.w = w; }
    }

    static class Graph {
        // internal node indices are 0..n-1 (we remap CSV IDs if non-contiguous)
        final List<List<Edge>> adj;
        final int n;
        final boolean hasNegativeEdge;
        // mapping (originalId -> idx) and reverse (idx -> originalId) for reporting
        final Map<Integer,Integer> id2idx;
        final int[] idx2id;

        Graph(List<int[]> rawEdges) {
            // collect all unique node ids
            Set<Integer> ids = new HashSet<>();
            boolean neg = false;
            for (int[] e : rawEdges) {
                ids.add(e[0]);
                ids.add(e[1]);
                // e[2] is long bits of double weight, but rawEdges may store directly;
                // we’ll interpret below as needed.
            }

            // build sorted list of ids for stable remap
            List<Integer> sorted = new ArrayList<>(ids);
            Collections.sort(sorted);
            int n = sorted.size();

            this.n = n;
            this.adj = new ArrayList<>(n);
            this.id2idx = new HashMap<>(n * 2);
            this.idx2id = new int[n];

            for (int i = 0; i < n; i++) {
                int id = sorted.get(i);
                id2idx.put(id, i);
                idx2id[i] = id;
                adj.add(new ArrayList<>());
            }

            for (int[] e : rawEdges) {
                int uId = e[0];
                int vId = e[1];
                double w = Double.longBitsToDouble(((long)e[2]) & 0xffffffffL);
                if (w < 0) neg = true;
                Integer ui = id2idx.get(uId);
                Integer vi = id2idx.get(vId);
                if (ui == null || vi == null) continue;
                adj.get(ui).add(new Edge(vi, w));
            }
            this.hasNegativeEdge = neg;
        }

        int remapId(int originalId) {
            Integer idx = id2idx.get(originalId);
            if (idx == null) throw new IllegalArgumentException("Node id not found: " + originalId);
            return idx;
        }
    }

    /* ----------------------------- CSV Loader ------------------------------ */

    // Reads CSV with header: u,v,weight
    static List<int[]> readEdgeList(String path) throws IOException {
        List<int[]> rows = new ArrayList<>(1 << 20); // pre-alloc for big graphs
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String line = br.readLine(); // header
            if (line == null) throw new IOException("Empty file: " + path);
            String s;
            while ((s = br.readLine()) != null) {
                if (s.isEmpty()) continue;
                String[] t = s.split(",", -1);
                if (t.length < 3) continue;
                int u = Integer.parseInt(t[0].trim());
                int v = Integer.parseInt(t[1].trim());
                double w = Double.parseDouble(t[2].trim());
                // store weight bits in int[2] element via Double.doubleToLongBits
                long bits = Double.doubleToLongBits(w);
                rows.add(new int[]{u, v, (int)bits});
            }
        }
        return rows;
    }

    // More robust loader (if needed). Currently unused.
    static List<long[]> readEdgeListPrecise(String path, boolean dummy) throws IOException {
        List<long[]> rows = new ArrayList<>(1 << 20);
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String line = br.readLine(); // header
            if (line == null) throw new IOException("Empty file: " + path);
            String s;
            while ((s = br.readLine()) != null) {
                if (s.isEmpty()) continue;
                String[] t = s.split(",", -1);
                if (t.length < 3) continue;
                int u = Integer.parseInt(t[0].trim());
                int v = Integer.parseInt(t[1].trim());
                double w = Double.parseDouble(t[2].trim());
                long bits = Double.doubleToLongBits(w);
                rows.add(new long[]{u, v, bits});
            }
        }
        return rows;
    }

    static Graph loadGraph(String csvPath) throws IOException {
        List<int[]> rawEdges = readEdgeList(csvPath);
        return new Graph(rawEdges);
    }

    /* ------------------------ Dijkstra ----------------------- */

    static class DijkstraResult {
        final double[] dist;
        final int[] parent;
        DijkstraResult(double[] d, int[] p) { dist = d; parent = p; }
    }

    static DijkstraResult dijkstra(Graph g, int src) {
        if (g.hasNegativeEdge) {
            System.out.println("⚠️  Graph has negative-weight edges; Dijkstra results may be invalid.");
        }
        double[] d = new double[g.n];
        int[] p = new int[g.n];
        Arrays.fill(d, Double.POSITIVE_INFINITY);
        Arrays.fill(p, -1);
        d[src] = 0.0;
        PriorityQueue<long[]> pq = new PriorityQueue<>(Comparator.comparingDouble(a -> Double.longBitsToDouble(a[1])));
        pq.add(new long[]{src, Double.doubleToLongBits(0.0)});

        boolean[] vis = new boolean[g.n];
        while (!pq.isEmpty()) {
            long[] cur = pq.poll();
            int u = (int)cur[0];
            double du = Double.longBitsToDouble(cur[1]);
            if (vis[u]) continue;
            vis[u] = true;
            if (du > d[u]) continue;

            for (Edge e : g.adj.get(u)) {
                int v = e.to;
                double nd = du + e.w;
                if (nd < d[v]) {
                    d[v] = nd;
                    p[v] = u;
                    pq.add(new long[]{v, Double.doubleToLongBits(nd)});
                }
            }
        }
        return new DijkstraResult(d, p);
    }
    
    /* ------------------------ Bellman–Ford ----------------------- */

    static class BellmanFordResult {
        final double[] dist;
        final int[] parent;
        final boolean hasNegCycle;
        BellmanFordResult(double[] d, int[] p, boolean c) { dist = d; parent = p; hasNegCycle = c; }
    }

    static BellmanFordResult bellmanFord(Graph g, int src) {
        double[] d = new double[g.n];
        int[] p = new int[g.n];
        Arrays.fill(d, Double.POSITIVE_INFINITY);
        Arrays.fill(p, -1);
        d[src] = 0.0;

        // Flatten edges
        List<int[]> edges = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        for (int u = 0; u < g.n; u++) {
            for (Edge e : g.adj.get(u)) {
                edges.add(new int[]{u, e.to});
                weights.add(e.w);
            }
        }

        // Relax N-1 times
        for (int i = 0; i < g.n - 1; i++) {
            boolean changed = false;
            for (int k = 0; k < edges.size(); k++) {
                int u = edges.get(k)[0], v = edges.get(k)[1];
                double w = weights.get(k);
                if (d[u] != Double.POSITIVE_INFINITY && d[u] + w < d[v]) {
                    d[v] = d[u] + w;
                    p[v] = u;
                    changed = true;
                }
            }
            if (!changed) break;
        }

        // Check negative cycle
        boolean negCycle = false;
        for (int k = 0; k < edges.size(); k++) {
            int u = edges.get(k)[0], v = edges.get(k)[1];
            double w = weights.get(k);
            if (d[u] != Double.POSITIVE_INFINITY && d[u] + w < d[v]) {
                negCycle = true;
                break;
            }
        }
        return new BellmanFordResult(d, p, negCycle);
    }

    /* -------------------------- Path reconstruction ------------------------- */

    static List<Integer> reconstructPath(int t, int[] parent) {
        List<Integer> path = new ArrayList<>();
        if (t < 0) return path;
        for (int cur = t; cur != -1; cur = parent[cur]) {
            path.add(cur);
        }
        Collections.reverse(path);
        return path;
    }

    static String nodeLabel(int originalId) {
        // For the Dammam dataset: originalId 0 -> DM001, 1 -> DM002, ...
        // Adjust this mapping if you use a different city or labelling scheme.
        return String.format("DM%03d", originalId + 1);
    }

    static String formatPath(List<Integer> path, Graph g) {
        if (path.isEmpty()) return "(no path)";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < path.size(); i++) {
            if (i > 0) sb.append(" -> ");
            int idx = path.get(i);
            int originalId = g.idx2id[idx];
            sb.append(nodeLabel(originalId));
        }
        return sb.toString();
    }

    /* -------------------------------- Main -------------------------------- */

    public static void main(String[] args) throws Exception {
        // Defaults for the Dammam emergency-routing dataset
        String defaultCsv = "src/shortestpathdemo/data/dammam_1000.csv";
        int defaultSourceId = 0;       // Emergency station (DM001)
        Integer defaultTargetId = 500; // Example destination (DM251)

        // If arguments are provided, they override the defaults:
        //   args[0] = CSV path
        //   args[1] = source node id
        //   args[2] = optional target node id
        String csv = (args.length >= 1) ? args[0] : defaultCsv;
        int sourceId = (args.length >= 2) ? Integer.parseInt(args[1]) : defaultSourceId;
        Integer targetId = (args.length >= 3) ? Integer.parseInt(args[2]) : defaultTargetId;

        System.out.println("Loading graph: " + csv);
        Graph g = loadGraph(csv);
        System.out.println("Nodes: " + g.n);
        long m = g.adj.stream().mapToLong(List::size).sum();
        System.out.println("Edges: " + m);
        if (g.hasNegativeEdge) {
            System.out.println("⚠️  Detected negative-weight edges in the graph.");
        }

        // Log the fixed emergency station and (optional) target in domain terms
        System.out.println("Emergency station (source): " + nodeLabel(sourceId) + " (id " + sourceId + ")");
        if (targetId != null) {
            System.out.println("Selected target: " + nodeLabel(targetId) + " (id " + targetId + ")");
        }

        int s = g.remapId(sourceId);
        Long tIdx = null;
        if (targetId != null) tIdx = (long) g.remapId(targetId);

        // Dijkstra
        long t0 = System.nanoTime();
        DijkstraResult dj = dijkstra(g, s);
        long t1 = System.nanoTime();

        // Bellman–Ford
        long t2 = System.nanoTime();
        BellmanFordResult bf = bellmanFord(g, s);
        long t3 = System.nanoTime();

        System.out.printf(Locale.US, "Dijkstra:      %.3f ms%n", (t1 - t0) / 1e6);
        System.out.printf(Locale.US, "Bellman-Ford:  %.3f ms%n", (t3 - t2) / 1e6);
        if (bf.hasNegCycle) {
            System.out.println("Bellman–Ford detected a NEGATIVE CYCLE (distances may be undefined).");
        }

        // sanity for non-negative graphs: distances should match (within epsilon)
        if (!g.hasNegativeEdge && !bf.hasNegCycle) {
            double maxAbsDiff = 0.0;
            for (int i = 0; i < g.n; i++) {
                double a = dj.dist[i], b = bf.dist[i];
                double diff = Math.abs(a - b);
                if (diff > maxAbsDiff) maxAbsDiff = diff;
            }
            System.out.printf(Locale.US, "Sanity (max |Dijkstra - BellmanFord|): %.6g%n", maxAbsDiff);
        }

        // optional: print one path
        if (tIdx != null) {
            int t = tIdx.intValue();
            List<Integer> pathD = reconstructPath(t, dj.parent);
            System.out.println("\nShortest path (Dijkstra) " + nodeLabel(sourceId) + " -> " + nodeLabel(targetId) + ":");
            System.out.println(formatPath(pathD, g));
            System.out.printf(Locale.US, "Total cost: %.6f%n", dj.dist[t]);

            List<Integer> pathB = reconstructPath(t, bf.parent);
            System.out.println("\nShortest path (Bellman–Ford) " + nodeLabel(sourceId) + " -> " + nodeLabel(targetId) + ":");
            System.out.println(formatPath(pathB, g));
            System.out.printf(Locale.US, "Total cost: %.6f%n", bf.dist[t]);
        }
    }
}
