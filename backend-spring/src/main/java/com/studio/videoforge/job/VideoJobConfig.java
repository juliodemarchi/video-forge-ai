package com.studio.videoforge.job;

import com.studio.videoforge.render.PythonVideoRenderer;
import com.studio.videoforge.render.VideoRenderer;
import com.studio.videoforge.service.VideoArtifactService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
@Profile("jobs")
class VideoJobConfig {

    @Bean
    VideoRenderer videoRenderer(VideoArtifactService artifacts) {
        return new PythonVideoRenderer(artifacts.projectRoot());
    }
}
