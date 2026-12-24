package com.roommates.video;

import java.util.List;

import com.roommates.video.dto.VideoCreateRequest;
import com.roommates.video.dto.VideoPatchRequest;
import com.roommates.video.dto.VideoResponse;
import com.roommates.video.dto.VideoUpdateRequest;

public interface VideoQueueService {
    List<VideoResponse> findAll(Long roomId, Long userId);

    VideoResponse findById(Long roomId, Long videoId, Long userId);

    VideoResponse create(Long roomId, VideoCreateRequest request, Long userId);

    VideoResponse update(Long roomId, Long videoId, VideoUpdateRequest request, Long userId);

    VideoResponse patch(Long roomId, Long videoId, VideoPatchRequest request, Long userId);

    void delete(Long roomId, Long videoId, Long userId);
}
