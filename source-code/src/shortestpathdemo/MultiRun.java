package shortestpathdemo;

import java.util.concurrent.*;

public class MultiRun {
    public static void main(String[] args) {
        int runs = 6; // Number of runs you want to execute at the same time

        ExecutorService executor = Executors.newFixedThreadPool(runs);

        for (int i = 1; i <= runs; i++) {
            int runId = i;
            executor.submit(() -> {
                try {
                    System.out.println("=== Run " + runId + " started ===");

                    String[] params = {
                        "src/shortestpathdemo/data/dammam_1000.csv", // path to Dammam CSV file
                        "0",   // source node (emergency station DM001)
                        "500"  // target node (example: DM251)
                    };
                    ShortestPathDemo.main(params); // Run your main algorithm

                    System.out.println("=== Run " + runId + " finished ===\n");
                } catch (Exception e) {
                    e.printStackTrace();
                }
            });
        }

        executor.shutdown(); // Close the thread pool after all tasks are submitted
    }
}
