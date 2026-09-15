package com.example.demo.place.controller;

import com.example.demo.common.exception.*;
import com.example.demo.common.response.ApiResponse;
import com.example.demo.place.service.SubmissionPhotoStore;
import com.example.demo.place.repository.CuratedPlaceRepository;
import com.example.demo.place.entity.PlaceVisibilityStatus;
import com.example.demo.admin.repository.AdminRepository;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.util.List;

/** 사진 응답은 JSON 대신 JPEG 바이트다. 대기 사진은 관리자 세션에서만 읽는다. */
@RestController
public class SubmissionPhotoController {
    private final SubmissionPhotoStore photos;
    private final AdminRepository admins;
    private final CuratedPlaceRepository places;
    public SubmissionPhotoController(SubmissionPhotoStore photos,AdminRepository admins,CuratedPlaceRepository places) {
        this.photos=photos;this.admins=admins;this.places=places;
    }
    @GetMapping("/api/admin/place-submissions/{id}/photos")
    public ApiResponse<List<Long>> list(Principal principal,@PathVariable Long id) {
        check(principal); return ApiResponse.ok(photos.ids(id));
    }
    @GetMapping(value="/api/admin/submission-photos/{id}",produces="image/jpeg")
    public byte[] adminPhoto(Principal principal,@PathVariable Long id,HttpServletResponse response) {
        check(principal); response.setHeader("Cache-Control","no-store");
        return photos.read(id,true);
    }
    @GetMapping(value="/api/place-photos/{id}",produces="image/jpeg")
    public byte[] publicPhoto(@PathVariable Long id,HttpServletResponse response) {
        response.setHeader("Cache-Control","no-store"); return photos.read(id,false);
    }
    @GetMapping("/api/places/{placeId}/content")
    public ApiResponse<Content> content(@PathVariable Long placeId) {
        var p=places.findByPlaceIdentityId(placeId).filter(x->x.getVisibilityStatus()==PlaceVisibilityStatus.ACTIVE)
                .orElseThrow(()->new BusinessException(ErrorCode.PLACE_SUBMISSION_NOT_FOUND));
        return ApiResponse.ok(new Content(p.getDescription(),photos.publicIds(placeId)));
    }
    private void check(Principal p) {
        if(p==null) throw new BusinessException(ErrorCode.ADMIN_UNAUTHORIZED);
        if(!admins.findByLoginId(p.getName()).map(a->a.isActive()).orElse(false))
            throw new BusinessException(ErrorCode.ADMIN_FORBIDDEN);
    }
    public record Content(String description,List<Long> photoIds) {}
}
