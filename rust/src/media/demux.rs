// spec: none (the packet model shared by the demuxers and muxers of this module; each demuxer
// and muxer cites the container specification it implements).

//! The common shape every demuxer produces and every muxer takes: tracks with a normalised codec
//! configuration, then packets in decode order with their bytes.

use super::error::MResult;
use super::model::{CodecId, TrackType};

/// A codec's configuration, normalised so every muxer can write it to its own container.
/// Each variant states the one byte layout it holds, whatever container it came from.
#[derive(Debug, Clone, PartialEq, Eq)]
pub(crate) enum CodecConfig {
    /// H.264: the AVCDecoderConfigurationRecord (the payload of MP4 `avcC`; Matroska
    /// `V_MPEG4/ISO/AVC` CodecPrivate is the same bytes). Samples are length-prefixed NAL units.
    Avc(Vec<u8>),
    /// H.265: the HEVCDecoderConfigurationRecord (MP4 `hvcC` payload = Matroska CodecPrivate).
    Hevc(Vec<u8>),
    /// AV1: the AV1CodecConfigurationRecord (MP4 `av1C` payload = Matroska CodecPrivate).
    Av1(Vec<u8>),
    /// VP9: the VPCodecConfigurationRecord with its full-box header (the payload of MP4 `vpcC`,
    /// version 1), when known. Matroska may carry none.
    Vp9(Option<Vec<u8>>),
    /// VP8: as VP9.
    Vp8(Option<Vec<u8>>),
    /// AAC: the AudioSpecificConfig (the DecoderSpecificInfo inside MP4 `esds`; Matroska `A_AAC`
    /// CodecPrivate is the same bytes).
    Aac(Vec<u8>),
    /// Opus: the identification header "OpusHead" as RFC 7845 §5.1 lays it out (little-endian;
    /// Matroska `A_OPUS` CodecPrivate). MP4 `dOps` is converted to and from it.
    Opus(Vec<u8>),
    /// Vorbis: the three header packets (identification, comment, setup), each whole.
    Vorbis(Vec<Vec<u8>>),
    /// FLAC: the metadata blocks (STREAMINFO first), each with its 4-octet header, without the
    /// "fLaC" marker (the payload of MP4 `dfLa` after its full-box header).
    Flac(Vec<u8>),
    /// AC-3: the payload of MP4 `dac3` (3 octets), when known.
    Ac3(Option<Vec<u8>>),
    /// E-AC-3: the payload of MP4 `dec3`, when known.
    Eac3(Option<Vec<u8>>),
    /// MP3 or MP2: no configuration.
    Mpeg1Audio,
    /// Anything else: the container's own private data, kept for the same container only.
    Other(Option<Vec<u8>>),
}

/// One track a demuxer found.
#[derive(Debug, Clone, PartialEq)]
pub(crate) struct DemuxTrack {
    pub kind: TrackType,
    pub codec: CodecId,
    pub config: CodecConfig,
    /// Ticks per second of this track's packet times and durations.
    pub timescale: u32,
    /// ISO 639-2 or BCP 47 language, `None` when undetermined.
    pub language: Option<String>,
    pub name: Option<String>,
    pub is_default: bool,
    /// Video: coded width and height in pixels.
    pub width: u32,
    pub height: u32,
    /// Audio: sample rate (Hz), channel count and bits per sample (0 when not stated).
    pub sample_rate: u32,
    pub channels: u32,
    pub bits_per_sample: u32,
    /// Opus and AAC: the samples of decoder delay to cut at the start (an edit list or CodecDelay), if known.
    pub priming_samples: Option<u64>,
}

/// One coded frame (or audio access unit) with its bytes.
#[derive(Debug, Clone, PartialEq, Eq)]
pub(crate) struct Packet {
    /// Index into the demuxer's tracks.
    pub track: usize,
    /// Decode time, in the track's timescale.
    pub dts: i64,
    /// Presentation time, in the track's timescale.
    pub pts: i64,
    /// Duration in the track's timescale, when the container states it.
    pub duration: Option<u64>,
    /// A random access point (sync sample, keyframe).
    pub keyframe: bool,
    pub data: Vec<u8>,
}

/// A container reader that yields packets.
pub(crate) trait Demuxer {
    /// The tracks, fixed once the demuxer is open.
    fn tracks(&self) -> &[DemuxTrack];
    /// The next packet in file order (decode order within each track), or `None` at the end.
    fn next_packet(&mut self) -> MResult<Option<Packet>>;
}

/// What a muxer wrote for one track: which input and input track it came from, and how much.
#[derive(Debug, Clone, PartialEq, Eq)]
pub(crate) struct MuxedTrack {
    /// Index of the input demuxer.
    pub input: usize,
    /// Index of the track in that demuxer.
    pub input_track: usize,
    pub codec: CodecId,
    pub packets: u64,
    pub bytes: u64,
    /// The track's duration in microseconds.
    pub duration_us: i64,
}
