package com.example.puzzle;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import java.util.*;

public class GameActivity extends AppCompatActivity {

    private PuzzleView puzzleView;
    private TextView scoreText, highScoreText;
    private Button undoButton;
    private LinearLayout pieceContainer;
    private List<PuzzlePiece> availablePieces = new ArrayList<>();
    private SharedPreferences prefs;
    private SoundPool soundPool;
    private int placeSound, clearSound;
    private static final int GRID_SIZE = 10;
    private int score = 0;
    private int highScore = 0;
    private boolean[][] grid = new boolean[GRID_SIZE][GRID_SIZE];
    private List<int[][]> pieceShapes = Arrays.asList(
        new int[][]{{1}}, // 1x1
        new int[][]{{1,1}}, // 1x2
        new int[][]{{1},{1}}, // 2x1
        new int[][]{{1,1},{1,0}}, // L
        new int[][]{{1,1},{0,1}}, // reverse L
        new int[][]{{1,1,1}}, // 1x3
        new int[][]{{1},{1},{1}}, // 3x1
        new int[][]{{1,1},{1,1}} // 2x2
    );

    private Stack<Move> history = new Stack<>();
    private PuzzlePiece selectedPiece = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_game);

        puzzleView = findViewById(R.id.puzzleView);
        scoreText = findViewById(R.id.scoreText);
        highScoreText = findViewById(R.id.highScoreText);
        undoButton = findViewById(R.id.undoButton);
        pieceContainer = findViewById(R.id.pieceContainer);

        prefs = getSharedPreferences("puzzle_prefs", MODE_PRIVATE);
        highScore = prefs.getInt("highscore", 0);
        highScoreText.setText("Best: " + highScore);

        setupSound();
        generateNewPieces();
        undoButton.setOnClickListener(v -> undo());

        puzzleView.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                float x = event.getX();
                float y = event.getY();
                int cellSize = puzzleView.getWidth() / GRID_SIZE;
                int col = (int) (x / cellSize);
                int row = (int) (y / cellSize);
                if (selectedPiece != null && canPlacePiece(selectedPiece.shape, row, col)) {
                    placePiece(selectedPiece, row, col);
                    selectedPiece = null;
                }
                return true;
            }
            return false;
        });
    }

    private void setupSound() {
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        soundPool = new SoundPool.Builder().setMaxStreams(2).setAudioAttributes(attrs).build();
        placeSound = soundPool.load(this, R.raw.place, 1);
        clearSound = soundPool.load(this, R.raw.clear, 1);
    }

    private void generateNewPieces() {
        availablePieces.clear();
        Random rand = new Random();
        for (int i = 0; i < 3; i++) {
            int[][] shape = pieceShapes.get(rand.nextInt(pieceShapes.size()));
            availablePieces.add(new PuzzlePiece(shape));
        }
        updatePieceUI();
    }

    private void updatePieceUI() {
        pieceContainer.removeAllViews();
        for (PuzzlePiece piece : availablePieces) {
            PieceView pieceView = new PieceView(this, piece.shape);
            pieceView.setOnClickListener(v -> {
                selectedPiece = piece;
                Toast.makeText(this, "Piece selected. Tap on grid to place.", Toast.LENGTH_SHORT).show();
            });
            pieceContainer.addView(pieceView);
        }
    }

    private boolean canPlacePiece(int[][] shape, int startRow, int startCol) {
        for (int r = 0; r < shape.length; r++) {
            for (int c = 0; c < shape[0].length; c++) {
                if (shape[r][c] == 1) {
                    int gridRow = startRow + r;
                    int gridCol = startCol + c;
                    if (gridRow < 0 || gridRow >= GRID_SIZE || gridCol < 0 || gridCol >= GRID_SIZE)
                        return false;
                    if (grid[gridRow][gridCol])
                        return false;
                }
            }
        }
        return true;
    }

    private void placePiece(PuzzlePiece piece, int startRow, int startCol) {
        // Save to history
        boolean[][] oldGrid = new boolean[GRID_SIZE][GRID_SIZE];
        for (int i = 0; i < GRID_SIZE; i++) System.arraycopy(grid[i], 0, oldGrid[i], 0, GRID_SIZE);
        history.push(new Move(oldGrid, score));

        // Place piece
        for (int r = 0; r < piece.shape.length; r++) {
            for (int c = 0; c < piece.shape[0].length; c++) {
                if (piece.shape[r][c] == 1) {
                    grid[startRow + r][startCol + c] = true;
                }
            }
        }
        soundPool.play(placeSound, 1, 1, 1, 0, 1);

        // Check for full rows/columns
        int linesCleared = 0;
        for (int i = 0; i < GRID_SIZE; i++) {
            boolean fullRow = true;
            for (int j = 0; j < GRID_SIZE; j++) if (!grid[i][j]) { fullRow = false; break; }
            if (fullRow) { clearRow(i); linesCleared++; }
        }
        for (int j = 0; j < GRID_SIZE; j++) {
            boolean fullCol = true;
            for (int i = 0; i < GRID_SIZE; i++) if (!grid[i][j]) { fullCol = false; break; }
            if (fullCol) { clearColumn(j); linesCleared++; }
        }
        if (linesCleared > 0) {
            soundPool.play(clearSound, 1, 1, 1, 0, 1);
            score += linesCleared * 10;
            if (score > highScore) {
                highScore = score;
                prefs.edit().putInt("highscore", highScore).apply();
            }
            updateScore();
        }

        availablePieces.remove(piece);
        if (availablePieces.isEmpty()) generateNewPieces();
        updatePieceUI();
        puzzleView.invalidate();

        if (isGameOver()) {
            new AlertDialog.Builder(this)
                .setTitle("Game Over")
                .setMessage("Score: " + score)
                .setPositiveButton("New Game", (d,w) -> resetGame())
                .setNegativeButton("Exit", (d,w) -> finish())
                .show();
        }
    }

    private void clearRow(int row) {
        Arrays.fill(grid[row], false);
    }
    private void clearColumn(int col) {
        for (int i = 0; i < GRID_SIZE; i++) grid[i][col] = false;
    }
    private void updateScore() {
        scoreText.setText("Score: " + score);
        highScoreText.setText("Best: " + highScore);
    }
    private boolean isGameOver() {
        for (PuzzlePiece piece : availablePieces) {
            for (int i = 0; i < GRID_SIZE; i++) {
                for (int j = 0; j < GRID_SIZE; j++) {
                    if (canPlacePiece(piece.shape, i, j)) return false;
                }
            }
        }
        return true;
    }
    private void undo() {
        if (!history.isEmpty()) {
            Move move = history.pop();
            for (int i = 0; i < GRID_SIZE; i++) System.arraycopy(move.grid, i, grid[i], 0, GRID_SIZE);
            score = move.score;
            updateScore();
            puzzleView.invalidate();
        }
    }
    private void resetGame() {
        grid = new boolean[GRID_SIZE][GRID_SIZE];
        score = 0;
        history.clear();
        updateScore();
        generateNewPieces();
        puzzleView.invalidate();
    }

    // Inner classes (static for XML inflation)
    static class PuzzlePiece {
        int[][] shape;
        PuzzlePiece(int[][] shape) { this.shape = shape; }
    }
    static class Move {
        boolean[][] grid;
        int score;
        Move(boolean[][] g, int s) { grid = g; score = s; }
    }

    public static class PuzzleView extends View {
        Paint gridPaint, blockPaint;
        boolean[][] grid;
        public PuzzleView(Context context) { super(context); init(); }
        public PuzzleView(Context context, AttributeSet attrs) { super(context, attrs); init(); }
        private void init() {
            gridPaint = new Paint(); gridPaint.setColor(Color.GRAY); gridPaint.setStrokeWidth(4);
            blockPaint = new Paint(); blockPaint.setShader(new LinearGradient(0,0,50,50, Color.parseColor("#FF6B6B"), Color.parseColor("#EE5A24"), Shader.TileMode.MIRROR));
        }
        public void setGrid(boolean[][] grid) { this.grid = grid; invalidate(); }
        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (grid == null) return;
            int w = getWidth();
            int cellSize = w / 10;
            for (int i = 0; i <= 10; i++) {
                canvas.drawLine(i*cellSize, 0, i*cellSize, w, gridPaint);
                canvas.drawLine(0, i*cellSize, w, i*cellSize, gridPaint);
            }
            for (int i = 0; i < 10; i++) {
                for (int j = 0; j < 10; j++) {
                    if (grid[i][j]) {
                        canvas.drawRect(j*cellSize+2, i*cellSize+2, (j+1)*cellSize-2, (i+1)*cellSize-2, blockPaint);
                    }
                }
            }
        }
    }

    public static class PieceView extends View {
        int[][] shape;
        Paint piecePaint;
        public PieceView(Context context, int[][] shape) {
            super(context);
            this.shape = shape;
            piecePaint = new Paint();
            piecePaint.setShader(new LinearGradient(0,0,80,80, Color.parseColor("#4A90E2"), Color.parseColor("#50E3C2"), Shader.TileMode.MIRROR));
            setLayoutParams(new LinearLayout.LayoutParams(200, 200));
        }
        @Override
        protected void onDraw(Canvas canvas) {
            int cellSize = getWidth() / 4;
            for (int r = 0; r < shape.length; r++) {
                for (int c = 0; c < shape[0].length; c++) {
                    if (shape[r][c] == 1) {
                        canvas.drawRect(c*cellSize+2, r*cellSize+2, (c+1)*cellSize-2, (r+1)*cellSize-2, piecePaint);
                    }
                }
            }
        }
    }
}
