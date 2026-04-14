import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import javax.imageio.ImageIO;

public class Server {

    public static void main(String[] args) throws Exception {

        HttpServer server = HttpServer.create(new InetSocketAddress(8081), 0);

        // Serve HTML
        server.createContext("/", exchange -> {
            byte[] response = Files.readAllBytes(new File("index.html").toPath());
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });

        // Serve JS
        server.createContext("/script.js", exchange -> {
            byte[] response = Files.readAllBytes(new File("script.js").toPath());
            exchange.getResponseHeaders().add("Content-Type", "application/javascript");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });

        // Serve CSS
        server.createContext("/style.css", exchange -> {
            byte[] response = Files.readAllBytes(new File("style.css").toPath());
            exchange.getResponseHeaders().add("Content-Type", "text/css");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });

        // Upload API
        server.createContext("/upload", new UploadHandler());

        server.setExecutor(null);
        server.start();

        System.out.println("🚀 Server running at http://localhost:8081");
    }
}

// ================= HANDLER =================

class UploadHandler implements HttpHandler {

    @Override
    public void handle(HttpExchange exchange) throws IOException {

        if (!exchange.getRequestMethod().equalsIgnoreCase("POST")) {
            exchange.sendResponseHeaders(405, -1);
            return;
        }

        File file = new File("temp.jpg");
        try (InputStream is = exchange.getRequestBody();
             FileOutputStream fos = new FileOutputStream(file)) {

            byte[] buffer = new byte[1024];
            int len;
            while ((len = is.read(buffer)) != -1) {
                fos.write(buffer, 0, len);
            }
        } catch (IOException e) {
            System.err.println("Error saving uploaded file: " + e.getMessage());
            String errorMessage = "Failed to save uploaded image.";
            exchange.sendResponseHeaders(500, errorMessage.length());
            OutputStream os = exchange.getResponseBody();
            os.write(errorMessage.getBytes());
            os.close();
            return;
        }

        BufferedImage image = null;
        try {
            image = ImageIO.read(file);
        } catch (IOException e) {
            System.err.println("Error reading image file: " + e.getMessage());
            String errorMessage = "Failed to read image file. Is it a valid image?";
            exchange.sendResponseHeaders(400, errorMessage.length());
            OutputStream os = exchange.getResponseBody();
            os.write(errorMessage.getBytes());
            os.close();
            return;
        } finally {
            // Ensure temp.jpg is deleted even if an error occurs
            if (file.exists()) {
                file.delete();
            }
        }

        if (image == null) {
            String errorMessage = "Uploaded file is not a valid image format.";
            exchange.sendResponseHeaders(400, errorMessage.length());
            OutputStream os = exchange.getResponseBody();
            os.write(errorMessage.getBytes());
            os.close();
            return;
        }

        try {
            // ===== ANALYSIS =====
            double noise = calculateNoise(image); // 0-1, higher = more real
            double edge = calculateEdgeStrength(image); // 0-1, higher = more real
            double colorVar = calculateColorVariance(image); // 0-1, higher = more real
            double texture = calculateTexture(image); // 0-1, higher = more real

            // Combine metrics into a final AI probability score (0-1)
            double aiProbability = 0.0;

            aiProbability += (1.0 - noise) * 0.3;
            if (edge < 0.2 || edge > 0.8) {
                aiProbability += 0.2;
            } else {
                aiProbability += (1.0 - edge) * 0.1;
            }
            aiProbability += (1.0 - colorVar) * 0.2;
            aiProbability += (1.0 - texture) * 0.2;

            aiProbability = Math.max(0.0, Math.min(1.0, aiProbability));

            int finalScore = (int) Math.round((1.0 - aiProbability) * 100);

            String resultStatus;
            if (finalScore >= 70) resultStatus = "REAL IMAGE";
            else if (finalScore <= 30) resultStatus = "AI GENERATED IMAGE";
            else resultStatus = "UNCERTAIN";

            String jsonResponse = String.format(
                "{\"status\": \"%s\", \"score\": %d, \"noise\": %.2f, \"edge\": %.2f, \"colorVar\": %.2f, \"texture\": %.2f}",
                resultStatus, finalScore, noise * 100, edge * 100, colorVar * 100, texture * 100
            );

            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, jsonResponse.length());

            OutputStream os = exchange.getResponseBody();
            os.write(jsonResponse.getBytes());
            os.close();
        } catch (Exception e) {
            System.err.println("Error during image analysis: " + e.getMessage());
            e.printStackTrace(); // Print stack trace for debugging
            String errorMessage = "Internal server error during analysis.";
            exchange.sendResponseHeaders(500, errorMessage.length());
            OutputStream os = exchange.getResponseBody();
            os.write(errorMessage.getBytes());
            os.close();
        }
    }

    // ===== METHODS =====

    private double calculateNoise(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        if (w == 0 || h == 0) return 0.0;

        double total = 0, totalSq = 0;
        int count = 0;

        // Sample pixels for calculation
        for (int x = 0; x < w; x += 2) {
            for (int y = 0; y < h; y += 2) {
                int rgb = img.getRGB(x, y);
                int gray = (rgb >> 16) & 0xff; // Red channel as approximation for grayscale

                total += gray;
                totalSq += gray * gray;
                count++;
            }
        }

        if (count == 0) return 0.0;

        double mean = total / count;
        double variance = (totalSq / count) - (mean * mean);

        // Normalize variance to a 0-1 range.
        // Typical variance for real images can be from 100-1000+. AI images often have very low variance (<50).
        // This is a heuristic, adjust as needed.
        return Math.min(1.0, variance / 1000.0); // Max variance of 1000 maps to 1.0
    }

    private double calculateEdgeStrength(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        if (w == 0 || h == 0) return 0.0;

        double sum = 0;
        int count = 0;

        // Simple Sobel-like approximation for edge detection
        for (int x = 1; x < w - 1; x += 2) {
            for (int y = 1; y < h - 1; y += 2) {
                int grayCenter = (img.getRGB(x, y) >> 16) & 0xff;
                int grayRight = (img.getRGB(x + 1, y) >> 16) & 0xff;
                int grayBottom = (img.getRGB(x, y + 1) >> 16) & 0xff;

                sum += Math.abs(grayCenter - grayRight) + Math.abs(grayCenter - grayBottom);
                count++;
            }
        }

        if (count == 0) return 0.0;

        double avgEdgeStrength = sum / count;

        // Normalize edge strength to a 0-1 range.
        // Real images often have higher average edge strength.
        return Math.min(1.0, avgEdgeStrength / 50.0); // Max avg edge strength of 50 maps to 1.0
    }

    private double calculateColorVariance(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        if (w == 0 || h == 0) return 0.0;

        double total = 0, totalSq = 0;
        int count = 0;

        for (int x = 0; x < w; x += 2) {
            for (int y = 0; y < h; y += 2) {
                int rgb = img.getRGB(x, y);
                int r = (rgb >> 16) & 0xff;
                int g = (rgb >> 8) & 0xff;
                int b = rgb & 0xff;

                int avg = (r + g + b) / 3;

                total += avg;
                totalSq += avg * avg;
                count++;
            }
        }

        if (count == 0) return 0.0;

        double mean = total / count;
        double variance = (totalSq / count) - (mean * mean);

        // Normalize color variance to a 0-1 range.
        // Real images tend to have higher color variance.
        return Math.min(1.0, variance / 500.0); // Max variance of 500 maps to 1.0
    }

    private double calculateTexture(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        if (w == 0 || h == 0) return 0.0;

        double sum = 0;
        int count = 0;

        // Simple texture measure: average difference between adjacent pixels
        for (int x = 1; x < w; x += 2) {
            for (int y = 1; y < h; y += 2) {
                int c1 = (img.getRGB(x, y) >> 16) & 0xff; // Red channel
                int c2 = (img.getRGB(x - 1, y - 1) >> 16) & 0xff; // Diagonal pixel

                sum += Math.abs(c1 - c2);
                count++;
            }
        }

        if (count == 0) return 0.0;

        double avgTexture = sum / count;

        // Normalize texture to a 0-1 range.
        return Math.min(1.0, avgTexture / 30.0); // Max avg texture of 30 maps to 1.0
    }
}