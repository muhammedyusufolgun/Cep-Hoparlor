using System.Buffers.Binary;
using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using NAudio.Wave;
using NAudio.Wave.SampleProviders;

const int Port = 45678;
const int Frame = 3840;
using var cancellation = new CancellationTokenSource();
Console.CancelKeyPress += (_, e) => { e.Cancel = true; cancellation.Cancel(); };
Console.OutputEncoding = Encoding.UTF8;
var token = cancellation.Token;
var folder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "CepHoparlor");
Directory.CreateDirectory(folder);
string Prompt(string text, string fallback = "")
{
    Console.Write(text + (fallback.Length > 0 ? " [Enter: kayıtlı değer]" : "") + ": ");
    var value = Console.ReadLine()?.Trim() ?? "";
    return value.Length == 0 ? fallback : value;
}
byte[] ParseKey(string s)
{
    var bytes = Convert.FromBase64String(s.Replace('-', '+').Replace('_', '/') + new string('=', (4 - s.Length % 4) % 4));
    if (bytes.Length != 32) throw new FormatException("Anahtar 32 bayt olmalı.");
    return bytes;
}
string NewKey() => Convert.ToBase64String(RandomNumberGenerator.GetBytes(32)).TrimEnd('=').Replace('+', '-').Replace('/', '_');
string Load(string name) => File.Exists(Path.Combine(folder, name)) ? File.ReadAllText(Path.Combine(folder, name)) : "";
void Save(string name, string data) => File.WriteAllText(Path.Combine(folder, name), data);
Console.WriteLine("Cep Hoparlör | Muhammed Yusuf OLGUN\nWi-Fi • 48 kHz stereo • AES-GCM\n1: PC sesini gönder\n2: PC hoparlöründen ses al\nCtrl+C: durdur");
var mode = Prompt("Seçim");
if (mode != "1" && mode != "2") return;
bool sender = mode == "1";
string host = "";
string secret;
try
{
    if (sender)
    {
        host = Prompt("Alıcının IP adresi", Load("remote-host"));
        secret = Prompt("Alıcının eşleştirme anahtarı", Load("remote-key"));
        if (host.Length == 0) throw new FormatException("Alıcının IP adresi gerekli.");
        ParseKey(secret);
        Save("remote-host", host); Save("remote-key", secret);
    }
    else
    {
        secret = Load("local-key");
        if (secret.Length == 0 || Prompt("Anahtar yenilensin mi? (e/H)") == "e") { secret = NewKey(); Save("local-key", secret); }
        Console.WriteLine("Alıcı adresleri: " + string.Join(" / ", Dns.GetHostAddresses(Dns.GetHostName()).Where(ip => ip.AddressFamily == AddressFamily.InterNetwork && !IPAddress.IsLoopback(ip))));
        Console.WriteLine("Eşleştirme anahtarı: " + secret + "\nYalnızca güvenilen cihazla paylaşın.");
    }
    var key = ParseKey(secret);
    while (!token.IsCancellationRequested)
    {
        try
        {
            using var tcp = sender ? await Connect(host, token) : await Accept(token);
            tcp.NoDelay = true; tcp.ReceiveTimeout = 7000; tcp.SendTimeout = 7000;
            using var registration = token.Register(() => tcp.Dispose());
            using var stream = tcp.GetStream();
            using var session = Handshake(stream, key, sender);
            Console.WriteLine("Güvenli bağlantı kuruldu.");
            if (sender) SendAudio(stream, session, token);
            else PlayAudio(stream, session, token);
        }
        catch (Exception e) when (!token.IsCancellationRequested) { Console.WriteLine("Yeniden bağlanılıyor: " + e.Message); }
        catch (Exception) when (token.IsCancellationRequested) { break; }
        if (!token.IsCancellationRequested) await Task.Delay(1500);
    }
}
catch (Exception e) { if (!token.IsCancellationRequested) Console.WriteLine(e.Message); }

async Task<TcpClient> Connect(string address, CancellationToken ct)
{
    var client = new TcpClient();
    try
    {
        using var timeout = CancellationTokenSource.CreateLinkedTokenSource(ct);
        timeout.CancelAfter(5000);
        await client.ConnectAsync(address, Port, timeout.Token); return client;
    }
    catch { client.Dispose(); throw; }
}
async Task<TcpClient> Accept(CancellationToken ct)
{
    var listener = new TcpListener(IPAddress.Any, Port);
    listener.Server.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
    listener.Start();
    try { Console.WriteLine("Eşleşen cihaz bekleniyor…"); return await listener.AcceptTcpClientAsync(ct); }
    finally { listener.Stop(); }
}
byte[] Hmac(byte[] key, string label, byte[] c, byte[] s) =>
    HMACSHA256.HashData(key, Encoding.ASCII.GetBytes(label).Concat(c).Concat(s).ToArray());
byte[] Read(Stream stream, int count) { var b = new byte[count]; stream.ReadExactly(b); return b; }
AudioCipher Handshake(Stream stream, byte[] key, bool send)
{
    byte[] c, s;
    if (send)
    {
        c = RandomNumberGenerator.GetBytes(32); stream.Write(c);
        s = Read(stream, 32);
        if (!CryptographicOperations.FixedTimeEquals(Read(stream, 32), Hmac(key, "CH1 receiver", c, s))) throw new IOException("Anahtar uyuşmuyor");
        stream.Write(Hmac(key, "CH1 sender", c, s));
    }
    else
    {
        c = Read(stream, 32); s = RandomNumberGenerator.GetBytes(32);
        stream.Write(s); stream.Write(Hmac(key, "CH1 receiver", c, s));
        if (!CryptographicOperations.FixedTimeEquals(Read(stream, 32), Hmac(key, "CH1 sender", c, s))) throw new IOException("Anahtar uyuşmuyor");
    }
    return new AudioCipher(Hmac(key, "CH1 audio", c, s));
}
void SendAudio(Stream stream, AudioCipher cipher, CancellationToken ct)
{
    using var capture = new WasapiLoopbackCapture();
    var source = new BufferedWaveProvider(capture.WaveFormat) { BufferDuration = TimeSpan.FromMilliseconds(250), DiscardOnBufferOverflow = true, ReadFully = true };
    Exception? captureError = null;
    capture.DataAvailable += (_, e) => source.AddSamples(e.Buffer, 0, e.BytesRecorded);
    capture.RecordingStopped += (_, e) => captureError = e.Exception ?? new IOException("Ses yakalama durdu");
    ISampleProvider samples = source.ToSampleProvider();
    if (samples.WaveFormat.Channels == 1) samples = new MonoToStereoSampleProvider(samples);
    else if (samples.WaveFormat.Channels != 2) throw new NotSupportedException("Windows varsayılan ses çıkışını stereo olarak ayarlayın.");
    if (samples.WaveFormat.SampleRate != 48000) samples = new WdlResamplingSampleProvider(samples, 48000);
    var pcm = new SampleToWaveProvider16(samples);
    capture.StartRecording();
    try
    {
        var frame = new byte[Frame];
        var clock = System.Diagnostics.Stopwatch.StartNew();
        long next = 0;
        while (!ct.IsCancellationRequested)
        {
            if (captureError != null) throw captureError;
            int count = pcm.Read(frame, 0, frame.Length);
            if (count < frame.Length) Array.Clear(frame, count, frame.Length-count);
            stream.Write(cipher.Encrypt(frame));
            next += 20;
            var elapsed = clock.ElapsedMilliseconds;
            if (next < elapsed - 40) { source.ClearBuffer(); next = elapsed; }
            int wait = (int)Math.Max(0, next - elapsed);
            if (ct.WaitHandle.WaitOne(wait)) break;
        }
    }
    finally { capture.StopRecording(); }
}
void PlayAudio(Stream stream, AudioCipher cipher, CancellationToken ct)
{
    var buffer = new BufferedWaveProvider(new WaveFormat(48000, 16, 2)) { BufferDuration = TimeSpan.FromMilliseconds(200), DiscardOnBufferOverflow = true };
    using var player = new WaveOutEvent { DesiredLatency = 80, NumberOfBuffers = 2 };
    player.Init(buffer); player.Play();
    while (!ct.IsCancellationRequested)
    {
        var data = cipher.Decrypt(Read(stream, Frame+16));
        if (buffer.BufferedDuration.TotalMilliseconds > 140) buffer.ClearBuffer();
        buffer.AddSamples(data, 0, data.Length);
    }
    player.Stop();
}

sealed class AudioCipher : IDisposable
{
    private readonly AesGcm aes;
    private long counter;
    public AudioCipher(byte[] key) { aes = new AesGcm(key, 16); CryptographicOperations.ZeroMemory(key); }
    byte[] Nonce()
    {
        if (counter < 0) throw new CryptographicException("Nonce limit");
        var nonce = new byte[12]; BinaryPrimitives.WriteInt64BigEndian(nonce.AsSpan(4), counter++); return nonce;
    }
    public byte[] Encrypt(byte[] pcm)
    {
        var result = new byte[pcm.Length+16]; aes.Encrypt(Nonce(), pcm, result.AsSpan(0,pcm.Length), result.AsSpan(pcm.Length)); return result;
    }
    public byte[] Decrypt(byte[] data)
    {
        var result = new byte[data.Length-16]; aes.Decrypt(Nonce(), data.AsSpan(0,result.Length), data.AsSpan(result.Length), result); return result;
    }
    public void Dispose() => aes.Dispose();
}
