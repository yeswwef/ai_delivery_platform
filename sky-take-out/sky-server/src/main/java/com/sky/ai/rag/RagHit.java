package com.sky.ai.rag;

import com.sky.entity.AiKnowledgeChunk;

public class RagHit {
    private final AiKnowledgeChunk chunk;
    private final double denseScore;
    private final double sparseScore;
    private final double rrfScore;

    public RagHit(AiKnowledgeChunk chunk, double denseScore, double sparseScore, double rrfScore) {
        this.chunk = chunk;
        this.denseScore = denseScore;
        this.sparseScore = sparseScore;
        this.rrfScore = rrfScore;
    }

    public AiKnowledgeChunk getChunk() {
        return chunk;
    }

    public double getDenseScore() {
        return denseScore;
    }

    public double getSparseScore() {
        return sparseScore;
    }

    public double getRrfScore() {
        return rrfScore;
    }
}
