package com.example.demo.place;
import com.example.demo.place.service.SubmissionPhotoStore;
import com.example.demo.place.entity.PlaceSubmission;
import com.example.demo.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.jdbc.core.JdbcTemplate;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
/** 실제 디코더로 형식·해상도·개수·설명 경계를 검사한다. DB를 사용하지 않는다. */
class SubmissionPhotoTest {
    final SubmissionPhotoStore store=new SubmissionPhotoStore(mock(JdbcTemplate.class));
    MockMultipartFile image(String format,int width) throws Exception {
        var out=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width,2,BufferedImage.TYPE_INT_RGB),format,out);
        return new MockMultipartFile("photos","file.jpg","image/jpeg",out.toByteArray());
    }
    @Test void acceptsFiveJpegsAndRejectsSix() throws Exception {
        var f=image("jpeg",2048);
        assertThat(store.validate(Collections.nCopies(5,f))).hasSize(5);
        assertThatThrownBy(()->store.validate(Collections.nCopies(6,f))).isInstanceOf(BusinessException.class);
    }
    @Test void rejectsRenamedPngOversizedDimensionsAndBytes() throws Exception {
        var png=image("png",10);var large=image("jpeg",2049);
        for(var f:List.of(png,large,new MockMultipartFile("photos",new byte[5_000_001]),new MockMultipartFile("photos",new byte[0])))
            assertThatThrownBy(()->store.validate(List.of(f))).isInstanceOf(BusinessException.class);
    }
    @Test void rejectsTruncatedJpeg() throws Exception {
        var f=image("jpeg",10);var bytes=f.getBytes();
        assertThatThrownBy(()->store.validate(List.of(new MockMultipartFile("photos",Arrays.copyOf(bytes,bytes.length-2)))))
                .isInstanceOf(BusinessException.class);
    }
    @Test void descriptionIsSeparateFromNoteAndLimited() {
        var s=PlaceSubmission.anonymousKakao("123","https://place.map.kakao.com/123")
                .facilities(null,null,com.example.demo.place.entity.ReportedAvailabilityStatus.AVAILABLE,null,null).build();
        s.describe(" 설명 ");assertThat(s.getSubmittedDescription()).isEqualTo("설명");assertThat(s.getNote()).isNull();
        s.describe(" ");assertThat(s.getSubmittedDescription()).isNull();
        assertThatThrownBy(()->s.describe("가".repeat(2001))).isInstanceOf(BusinessException.class);
    }
}
