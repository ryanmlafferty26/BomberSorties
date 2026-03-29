import javax.swing.*;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.File;

public class TankerMissileChart extends JPanel {
    private String[] scenarios = {
            "MC Rate 40%",
            "MC Rate 45%",
            "MC Rate 50%",
            "MC Rate 55%",
            "MC Rate 60%",
            "MC Rate 65%",
            "MC Rate 70%"
    };

    private int[] missiles = {2500, 2771, 3090, 3392, 3645, 4046, 4422};

    private final int PADDING_LEFT = 250;
    private final int PADDING_RIGHT = 50;
    private final int PADDING_TOP = 60;
    private final int PADDING_BOTTOM = 50;
    private final Color BAR_COLOR = new Color(130, 130, 130);
    private final Color TEXT_COLOR = new Color(0, 0, 0);
    private final Color GRID_COLOR = new Color(200, 200, 200);
    private final Color VALUE_COLOR = new Color(0, 0, 0);

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2d = (Graphics2D) g;
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.setBackground(Color.WHITE);
        g2d.clearRect(0, 0, getWidth(), getHeight());

        int width = getWidth();
        int height = getHeight();

        // Draw title
        g2d.setColor(TEXT_COLOR);
        g2d.setFont(new Font("Arial", Font.BOLD, 16));
        String title = "Figure 1. US Strategic Bomber Standoff Missiles Fired by MC Rate";
        g2d.drawString(title, 30, 35);

        // Calculate plot area
        int plotWidth = width - PADDING_LEFT - PADDING_RIGHT;
        int plotHeight = height - PADDING_TOP - PADDING_BOTTOM;
        int plotX = PADDING_LEFT;
        int plotY = PADDING_TOP;

        // Draw grid lines
        drawGridLines(g2d, plotX, plotY, plotWidth, plotHeight);

        // Draw y-axis line
        g2d.setColor(new Color(0, 0, 0));
        g2d.setStroke(new BasicStroke(1.5f));
        g2d.drawLine(plotX, plotY, plotX, plotY + plotHeight);

        // Draw x-axis line
        g2d.drawLine(plotX, plotY + plotHeight, plotX + plotWidth, plotY + plotHeight);

        // Draw x-axis labels and tick marks
        drawXAxisLabels(g2d, plotX, plotY + plotHeight, plotWidth);

        // Draw bars and values
        drawBars(g2d, plotX, plotY, plotWidth, plotHeight);

        // Draw scenario labels
        drawScenarioLabels(g2d, plotX, plotY, plotHeight);
    }

    private void drawGridLines(Graphics2D g2d, int x, int y, int width, int height) {
        g2d.setColor(GRID_COLOR);
        g2d.setStroke(new BasicStroke(0.5f));

        int maxValue = 4500;
        int step = 50;

        for (int i = 0; i <= maxValue; i += step) {
            int xPos = x + (int) ((i / (double) maxValue) * width);
            g2d.drawLine(xPos, y, xPos, y + height);

            // Draw tick label every 500
            if (i % 500 == 0) {
                g2d.setColor(TEXT_COLOR);
                g2d.setFont(new Font("Arial", Font.PLAIN, 10));
                String label = String.valueOf(i);
                FontMetrics fm = g2d.getFontMetrics();
                g2d.drawString(label, xPos - fm.stringWidth(label) / 2, y + height + 20);
                g2d.setColor(GRID_COLOR);
            }
        }
    }

    private void drawXAxisLabels(Graphics2D g2d, int x, int y, int width) {
        g2d.setColor(TEXT_COLOR);
        g2d.setFont(new Font("Arial", Font.PLAIN, 10));

        for (int i = 0; i <= 4500; i += 500) {
            int xPos = x + (int) ((i / 4500.0) * width);
            g2d.drawLine(xPos, y, xPos, y + 5);
        }
    }

    private void drawScenarioLabels(Graphics2D g2d, int x, int y, int height) {
        g2d.setColor(TEXT_COLOR);
        g2d.setFont(new Font("Arial", Font.PLAIN, 12));
        FontMetrics fm = g2d.getFontMetrics();

        int barHeight = height / scenarios.length;

        for (int i = 0; i < scenarios.length; i++) {
            int yPos = y + (i * barHeight) + barHeight / 2 + fm.getAscent() / 2 - 3;
            int labelX = x - 10 - fm.stringWidth(scenarios[i]);
            g2d.drawString(scenarios[i], labelX, yPos);
        }
    }

    private void drawBars(Graphics2D g2d, int x, int y, int width, int height) {
        int maxValue = 4500;
        int barHeight = height / missiles.length;
        int barThickness = (int) (barHeight * 0.6);

        for (int i = 0; i < missiles.length; i++) {
            int barWidth = (int) ((missiles[i] / (double) maxValue) * width);
            int barY = y + (i * barHeight) + (barHeight - barThickness) / 2;

            // Draw bar
            g2d.setColor(BAR_COLOR);
            g2d.fillRect(x, barY, barWidth, barThickness);

            // Draw value label at end of bar
            g2d.setColor(VALUE_COLOR);
            g2d.setFont(new Font("Arial", Font.PLAIN, 11));
            String valueStr = String.valueOf(missiles[i]);
            FontMetrics fm = g2d.getFontMetrics();
            int labelX = x + barWidth + 8;
            int labelY = barY + fm.getAscent();
            g2d.drawString(valueStr, labelX, labelY);
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Standoff Missiles by MC Rate");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.setSize(1200, 600);
            frame.setLocationRelativeTo(null);

            TankerMissileChart chart = new TankerMissileChart();
            frame.add(chart);
            frame.setVisible(true);

            // Save chart as PNG
            SwingUtilities.invokeLater(() -> {
                BufferedImage image = new BufferedImage(1200, 600, BufferedImage.TYPE_INT_RGB);
                Graphics2D g2d = image.createGraphics();
                g2d.setColor(Color.WHITE);
                g2d.fillRect(0, 0, 1200, 600);
                chart.setSize(1200, 600);
                chart.paintComponent(g2d);
                g2d.dispose();

                try {
                    ImageIO.write(image, "png", new File("tanker_missiles_plot.png"));
                    System.out.println("Chart saved as 'tanker_missiles_plot.png'");
                } catch (Exception e) {
                    e.printStackTrace();
                }
            });
        });
    }
}