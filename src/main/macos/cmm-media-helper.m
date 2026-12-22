#import <AppKit/AppKit.h>
#import <MediaPlayer/MediaPlayer.h>
#import <stdio.h>
#import <stdlib.h>
#import <string.h>

static NSString *unescapeField(const char *raw) {
    NSMutableString *out = [NSMutableString string];
    for (size_t i = 0; raw[i] != '\0'; i++) {
        if (raw[i] == '\\' && raw[i + 1] != '\0') {
            i++;
            if (raw[i] == 't') [out appendString:@"\t"];
            else if (raw[i] == 'n') [out appendString:@"\n"];
            else if (raw[i] == 'r') [out appendString:@"\r"];
            else [out appendFormat:@"%c", raw[i]];
        } else {
            size_t start = i;
            while (raw[i] != '\0' && raw[i] != '\\') i++;
            NSData *chunk = [NSData dataWithBytes:raw + start length:i - start];
            NSString *s = [[NSString alloc] initWithData:chunk encoding:NSUTF8StringEncoding];
            if (s) [out appendString:s];
            i--;
        }
    }
    return out;
}

static void emit(const char *line) {
    fputs(line, stdout);
    fputc('\n', stdout);
    fflush(stdout);
}

@interface MediaBridge : NSObject
@property (nonatomic, copy) NSString *artPath;
@property (nonatomic, strong) MPMediaItemArtwork *artwork;
- (void)install;
- (void)clear;
- (void)applyFields:(NSArray<NSString *> *)fields;
@end

@implementation MediaBridge

- (void)install {
    MPRemoteCommandCenter *commands = [MPRemoteCommandCenter sharedCommandCenter];
    [commands.playCommand addTargetWithHandler:^MPRemoteCommandHandlerStatus(MPRemoteCommandEvent *e) {
        emit("PLAY");
        return MPRemoteCommandHandlerStatusSuccess;
    }];
    [commands.pauseCommand addTargetWithHandler:^MPRemoteCommandHandlerStatus(MPRemoteCommandEvent *e) {
        emit("PAUSE");
        return MPRemoteCommandHandlerStatusSuccess;
    }];
    [commands.togglePlayPauseCommand addTargetWithHandler:^MPRemoteCommandHandlerStatus(MPRemoteCommandEvent *e) {
        emit("TOGGLE");
        return MPRemoteCommandHandlerStatusSuccess;
    }];
    [commands.nextTrackCommand addTargetWithHandler:^MPRemoteCommandHandlerStatus(MPRemoteCommandEvent *e) {
        emit("NEXT");
        return MPRemoteCommandHandlerStatusSuccess;
    }];
    [commands.previousTrackCommand addTargetWithHandler:^MPRemoteCommandHandlerStatus(MPRemoteCommandEvent *e) {
        emit("PREV");
        return MPRemoteCommandHandlerStatusSuccess;
    }];
    [commands.changePlaybackPositionCommand addTargetWithHandler:^MPRemoteCommandHandlerStatus(MPRemoteCommandEvent *e) {
        MPChangePlaybackPositionCommandEvent *seek = (MPChangePlaybackPositionCommandEvent *)e;
        char buf[64];
        snprintf(buf, sizeof(buf), "SEEK\t%.6f", seek.positionTime);
        emit(buf);
        return MPRemoteCommandHandlerStatusSuccess;
    }];
}

- (MPMediaItemArtwork *)artworkForPath:(NSString *)path {
    if (path.length == 0) {
        self.artPath = nil;
        self.artwork = nil;
        return nil;
    }
    if ([path isEqualToString:self.artPath]) return self.artwork;
    self.artPath = path;
    NSImage *image = [[NSImage alloc] initWithContentsOfFile:path];
    if (!image) {
        self.artwork = nil;
        return nil;
    }
    self.artwork = [[MPMediaItemArtwork alloc] initWithBoundsSize:CGSizeMake(512.0, 512.0) requestHandler:^NSImage *(CGSize size) {
        return image;
    }];
    return self.artwork;
}

- (void)clear {
    MPNowPlayingInfoCenter *center = [MPNowPlayingInfoCenter defaultCenter];
    center.nowPlayingInfo = nil;
    center.playbackState = MPNowPlayingPlaybackStateStopped;
}

- (void)applyFields:(NSArray<NSString *> *)fields {
    if (fields.count < 9) return;
    NSString *title = fields[1];
    NSString *artist = fields[2];
    NSString *album = fields[3];
    NSString *artPath = fields[4];
    double duration = fields[5].doubleValue;
    double position = fields[6].doubleValue;
    BOOL playing = fields[7].integerValue != 0;
    double rate = fields[8].doubleValue;

    NSMutableDictionary *info = [NSMutableDictionary dictionary];
    info[MPMediaItemPropertyTitle] = title;
    info[MPMediaItemPropertyArtist] = artist;
    info[MPMediaItemPropertyAlbumTitle] = album;
    MPMediaItemArtwork *art = [self artworkForPath:artPath];
    if (art) info[MPMediaItemPropertyArtwork] = art;
    if (duration > 0.0 && isfinite(duration)) {
        info[MPMediaItemPropertyPlaybackDuration] = @(duration);
    }
    info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = @(position);
    info[MPNowPlayingInfoPropertyPlaybackRate] = @(playing ? rate : 0.0);

    MPNowPlayingInfoCenter *center = [MPNowPlayingInfoCenter defaultCenter];
    center.nowPlayingInfo = info;
    center.playbackState = playing ? MPNowPlayingPlaybackStatePlaying : MPNowPlayingPlaybackStatePaused;
}

@end

int main(int argc, const char *argv[]) {
    @autoreleasepool {
        NSApplication *app = [NSApplication sharedApplication];
        [app setActivationPolicy:NSApplicationActivationPolicyAccessory];
        MediaBridge *bridge = [[MediaBridge alloc] init];
        [bridge install];

        dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
            char *line = NULL;
            size_t cap = 0;
            ssize_t len;
            while ((len = getline(&line, &cap, stdin)) != -1) {
                while (len > 0 && (line[len - 1] == '\n' || line[len - 1] == '\r')) {
                    line[--len] = '\0';
                }
                if (strcmp(line, "QUIT") == 0) break;
                if (strcmp(line, "CLEAR") == 0) {
                    dispatch_async(dispatch_get_main_queue(), ^{ [bridge clear]; });
                    continue;
                }
                NSMutableArray<NSString *> *fields = [NSMutableArray array];
                char *cursor = line;
                for (;;) {
                    char *tab = strchr(cursor, '\t');
                    if (tab) *tab = '\0';
                    [fields addObject:unescapeField(cursor)];
                    if (!tab) break;
                    cursor = tab + 1;
                }
                if (fields.count >= 9 && [fields[0] isEqualToString:@"SHOW"]) {
                    NSArray<NSString *> *snapshot = [fields copy];
                    dispatch_async(dispatch_get_main_queue(), ^{ [bridge applyFields:snapshot]; });
                }
            }
            free(line);
            dispatch_async(dispatch_get_main_queue(), ^{
                [bridge clear];
                [app terminate:nil];
            });
        });

        [app run];
    }
    return 0;
}
