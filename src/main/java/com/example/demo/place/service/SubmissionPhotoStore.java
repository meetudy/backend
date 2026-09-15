package com.example.demo.place.service;

import com.example.demo.common.exception.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.*;
import java.util.*;

/** 파일 데이터는 전용 SQL에서만 읽는다. 목록 조회에 BLOB을 포함하지 않는다. */
@Service
public class SubmissionPhotoStore {
    private final JdbcTemplate jdbc;
    public SubmissionPhotoStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public List<byte[]> validate(List<MultipartFile> files) {
        if (files == null) return List.of();
        if (files.size() > 5) throw invalid();
        List<byte[]> result = new ArrayList<>();
        long total = 0;
        for (var file : files) {
            if (file == null || file.isEmpty() || file.getSize() > 5_000_000) throw invalid();
            total += file.getSize();
            if (total > 25_000_000) throw invalid();
            try {
                byte[] bytes;
                try (var input = file.getInputStream()) { bytes = input.readNBytes(5_000_001); }
                if (bytes.length == 0 || bytes.length > 5_000_000) throw invalid();
                try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                    var readers = ImageIO.getImageReaders(input);
                    if (!readers.hasNext()) throw invalid();
                    var reader = readers.next();
                    try {
                        reader.setInput(input);
                        if (!reader.getFormatName().equalsIgnoreCase("JPEG") || reader.getWidth(0) > 2048
                                || reader.getHeight(0) > 2048 || reader.getWidth(0) < 1 || reader.getHeight(0) < 1) throw invalid();
                        if (reader.read(0) == null) throw invalid();
                    } finally { reader.dispose(); }
                }
                if (bytes.length < 4 || (bytes[bytes.length-2] & 255) != 255 || (bytes[bytes.length-1] & 255) != 217) throw invalid();
                result.add(bytes);
            } catch (IOException ex) { throw invalid(); }
        }
        return result;
    }
    public void save(Long submissionId, List<byte[]> images) {
        for (int i=0; i<images.size(); i++) jdbc.update(
                "INSERT INTO place_submission_photo(submission_id,display_order,image_data) VALUES (?,?,?)",
                submissionId, i+1, images.get(i));
    }
    public List<Long> ids(Long submissionId) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM place_submission WHERE id=?)", Boolean.class, submissionId)))
            throw new BusinessException(ErrorCode.PLACE_SUBMISSION_NOT_FOUND);
        return jdbc.queryForList("SELECT id FROM place_submission_photo WHERE submission_id=? ORDER BY display_order",Long.class,submissionId);
    }
    public byte[] read(Long id, boolean admin) {
        var rows = jdbc.query("SELECT p.image_data FROM place_submission_photo p JOIN place_submission s ON s.id=p.submission_id "
                + (admin ? "" : "JOIN curated_place c ON c.id=s.resolved_curated_place_id ")
                + "WHERE p.id=? " + (admin ? "" : "AND s.submission_status='APPROVED' AND c.visibility_status='ACTIVE'"),
                (rs,n)->rs.getBytes(1),id);
        if (rows.isEmpty()) throw new BusinessException(ErrorCode.PLACE_SUBMISSION_NOT_FOUND);
        return rows.getFirst();
    }
    public List<Long> publicIds(Long placeId) {
        return jdbc.queryForList("SELECT p.id FROM place_submission_photo p JOIN place_submission s ON s.id=p.submission_id "
                + "JOIN curated_place c ON c.id=s.resolved_curated_place_id WHERE c.place_identity_id=? "
                + "AND c.visibility_status='ACTIVE' AND s.submission_status='APPROVED' ORDER BY s.reviewed_at,s.id,p.display_order", Long.class,placeId);
    }
    private static BusinessException invalid() { return new BusinessException(ErrorCode.INVALID_PLACE_SUBMISSION,"사진은 JPEG 0~5장, 긴 변 2048px, 장당 5MB 이하여야 한다"); }
}
