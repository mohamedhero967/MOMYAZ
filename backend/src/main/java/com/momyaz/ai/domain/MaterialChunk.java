package com.momyaz.ai.domain;

import com.momyaz.common.domain.BaseEntity;
import com.momyaz.course.domain.Course;
import com.momyaz.course.domain.CourseMaterial;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "material_chunks")
public class MaterialChunk extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "material_id", nullable = false)
    private CourseMaterial material;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @Column(name = "chunk_index", nullable = false)
    private int chunkIndex;

    @Column(name = "page_or_slide_number", nullable = false)
    private int pageOrSlideNumber;

    @Column(name = "location_label", nullable = false, length = 64)
    private String locationLabel;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "embedding_json", columnDefinition = "TEXT")
    private String embeddingJson;

    public CourseMaterial getMaterial() { return material; }
    public void setMaterial(CourseMaterial material) { this.material = material; }
    public Course getCourse() { return course; }
    public void setCourse(Course course) { this.course = course; }
    public int getChunkIndex() { return chunkIndex; }
    public void setChunkIndex(int chunkIndex) { this.chunkIndex = chunkIndex; }
    public int getPageOrSlideNumber() { return pageOrSlideNumber; }
    public void setPageOrSlideNumber(int pageOrSlideNumber) { this.pageOrSlideNumber = pageOrSlideNumber; }
    public String getLocationLabel() { return locationLabel; }
    public void setLocationLabel(String locationLabel) { this.locationLabel = locationLabel; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getEmbeddingJson() { return embeddingJson; }
    public void setEmbeddingJson(String embeddingJson) { this.embeddingJson = embeddingJson; }
}
