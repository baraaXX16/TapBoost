// Tap Boost for PC: a small always-on-top window with one ON/OFF button.
// It runs the "tapmid" helper on a USB-connected Android tablet through adb.
// The helper adds one more tap after each short tap on the tablet.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Reflection;
using System.Text;
using System.Threading;
using System.Windows.Forms;

namespace TapBoostPC
{
    static class Program
    {
        [STAThread]
        static void Main()
        {
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Application.Run(new MainForm());
        }
    }

    class MainForm : Form
    {
        const int RUN_SECONDS = 86400;
        const string REMOTE = "/data/local/tmp/tm";

        ComboBox cmbDevices;
        Button btnRefresh;
        Button btnToggle;
        NumericUpDown numGap;
        NumericUpDown numTaps;
        Label lblStatus;
        TextBox txtLog;
        System.Windows.Forms.Timer timer;

        string adb = null;
        string toolsDir = null;
        string tmPath = null;
        string serial = "";

        bool on = false;
        bool starting = false;
        bool stopping = false;
        bool closing = false;
        Process tmProc = null;
        int tmPid = 0;

        public MainForm()
        {
            Text = "Tap Boost PC";
            FormBorderStyle = FormBorderStyle.FixedSingle;
            MaximizeBox = false;
            StartPosition = FormStartPosition.Manual;
            ClientSize = new Size(330, 430);
            TopMost = true;
            BackColor = Color.FromArgb(23, 23, 27);
            Font = new Font("Segoe UI", 10f);

            Label l1 = new Label();
            l1.Text = "Tablet:";
            l1.ForeColor = Color.FromArgb(200, 200, 206);
            l1.Location = new Point(12, 14);
            l1.AutoSize = true;
            Controls.Add(l1);

            cmbDevices = new ComboBox();
            cmbDevices.DropDownStyle = ComboBoxStyle.DropDownList;
            cmbDevices.Location = new Point(70, 10);
            cmbDevices.Width = 190;
            cmbDevices.SelectedIndexChanged += OnDeviceChanged;
            Controls.Add(cmbDevices);

            btnRefresh = new Button();
            btnRefresh.Text = "Find";
            btnRefresh.Location = new Point(266, 9);
            btnRefresh.Size = new Size(52, 26);
            btnRefresh.FlatStyle = FlatStyle.Flat;
            btnRefresh.ForeColor = Color.White;
            btnRefresh.BackColor = Color.FromArgb(60, 60, 68);
            btnRefresh.Click += delegate { RefreshDevices(true); };
            Controls.Add(btnRefresh);

            btnToggle = new Button();
            btnToggle.Location = new Point(12, 48);
            btnToggle.Size = new Size(306, 92);
            btnToggle.FlatStyle = FlatStyle.Flat;
            btnToggle.FlatAppearance.BorderSize = 0;
            btnToggle.Font = new Font("Segoe UI", 24f, FontStyle.Bold);
            btnToggle.ForeColor = Color.White;
            btnToggle.Text = "OFF";
            btnToggle.BackColor = Color.FromArgb(85, 85, 94);
            btnToggle.Click += delegate { OnToggle(); };
            Controls.Add(btnToggle);

            lblStatus = new Label();
            lblStatus.Location = new Point(14, 150);
            lblStatus.Size = new Size(302, 56);
            lblStatus.ForeColor = Color.FromArgb(210, 210, 216);
            lblStatus.Font = new Font("Segoe UI", 9.5f);
            lblStatus.Text = "Looking for the tablet...";
            Controls.Add(lblStatus);

            Label l2 = new Label();
            l2.Text = "Gap (ms):";
            l2.ForeColor = Color.FromArgb(200, 200, 206);
            l2.Location = new Point(14, 216);
            l2.AutoSize = true;
            Controls.Add(l2);

            numGap = new NumericUpDown();
            numGap.Minimum = 0;
            numGap.Maximum = 500;
            numGap.Value = 40;
            numGap.Location = new Point(92, 212);
            numGap.Width = 56;
            Controls.Add(numGap);

            Label l3 = new Label();
            l3.Text = "Taps:";
            l3.ForeColor = Color.FromArgb(200, 200, 206);
            l3.Location = new Point(160, 216);
            l3.AutoSize = true;
            Controls.Add(l3);

            numTaps = new NumericUpDown();
            numTaps.Minimum = 2;
            numTaps.Maximum = 20;
            numTaps.Value = 2;
            numTaps.Location = new Point(210, 212);
            numTaps.Width = 56;
            Controls.Add(numTaps);

            txtLog = new TextBox();
            txtLog.Multiline = true;
            txtLog.ReadOnly = true;
            txtLog.ScrollBars = ScrollBars.Vertical;
            txtLog.Location = new Point(12, 248);
            txtLog.Size = new Size(306, 170);
            txtLog.BackColor = Color.FromArgb(32, 32, 38);
            txtLog.ForeColor = Color.FromArgb(190, 190, 198);
            txtLog.Font = new Font("Consolas", 8.5f);
            Controls.Add(txtLog);

            timer = new System.Windows.Forms.Timer();
            timer.Interval = 2000;
            timer.Tick += delegate { if (!on && !starting && !stopping) RefreshDevices(false); };
            timer.Start();

            FormClosing += OnClosing;
        }

        protected override void OnLoad(EventArgs e)
        {
            base.OnLoad(e);
            Rectangle wa = Screen.PrimaryScreen.WorkingArea;
            Location = new Point(wa.Right - Width - 12, wa.Top + 80);

            try
            {
                toolsDir = Path.Combine(Path.GetTempPath(), "TapBoostPC");
                Directory.CreateDirectory(toolsDir);
                WriteResource("adb", Path.Combine(toolsDir, "adb.exe"));
                WriteResource("AdbWinApi.dll", Path.Combine(toolsDir, "AdbWinApi.dll"));
                WriteResource("AdbWinUsbApi.dll", Path.Combine(toolsDir, "AdbWinUsbApi.dll"));
                tmPath = Path.Combine(toolsDir, "tm");
                WriteResource("tm", tmPath);
            }
            catch (Exception ex)
            {
                Log("Tool file error: " + ex.Message);
            }
            adb = FindAdb();
            if (adb == null)
            {
                SetStatus("adb.exe not found. Put adb.exe next to TapBoostPC.exe, or install platform-tools.");
            }
            else
            {
                Log("adb: " + adb);
            }
            RefreshDevices(true);
        }

        string FindAdb()
        {
            if (toolsDir != null)
            {
                string p = Path.Combine(toolsDir, "adb.exe");
                if (File.Exists(p)) return p;
            }
            string exeDir = Path.GetDirectoryName(Application.ExecutablePath);
            List<string> tests = new List<string>();
            tests.Add(Path.Combine(exeDir, "adb.exe"));
            tests.Add(Path.Combine(exeDir, "platform-tools", "adb.exe"));
            string env = Environment.GetEnvironmentVariable("PATH") ?? "";
            foreach (string d in env.Split(';'))
            {
                if (d.Trim().Length > 0) tests.Add(Path.Combine(d.Trim(), "adb.exe"));
            }
            tests.Add(@"C:\LDPlayer\LDPlayer14\adb.exe");
            tests.Add(@"C:\LDPlayer\LDPlayer9\adb.exe");
            tests.Add(@"C:\platform-tools\adb.exe");
            tests.Add(@"C:\adb\adb.exe");
            tests.Add(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), @"Android\Sdk\platform-tools\adb.exe"));
            foreach (string t in tests)
            {
                if (File.Exists(t)) return t;
            }
            return null;
        }

        void WriteResource(string name, string toFile)
        {
            Assembly asm = Assembly.GetExecutingAssembly();
            string found = null;
            foreach (string n in asm.GetManifestResourceNames())
            {
                if (n == name || n.EndsWith("." + name)) { found = n; break; }
            }
            if (found == null) return;
            byte[] data;
            using (Stream s = asm.GetManifestResourceStream(found))
            {
                using (MemoryStream ms = new MemoryStream())
                {
                    s.CopyTo(ms);
                    data = ms.ToArray();
                }
            }
            if (File.Exists(toFile) && new FileInfo(toFile).Length == data.Length) return;
            try
            {
                File.WriteAllBytes(toFile, data);
            }
            catch (Exception)
            {
                // The file may be locked by a running adb. Old copy is fine.
            }
        }

        string RunAdb(string args, int timeoutMs)
        {
            if (adb == null) return "";
            StringBuilder sb = new StringBuilder();
            try
            {
                ProcessStartInfo psi = new ProcessStartInfo(adb, args);
                psi.UseShellExecute = false;
                psi.CreateNoWindow = true;
                psi.RedirectStandardOutput = true;
                psi.RedirectStandardError = true;
                psi.RedirectStandardInput = true;
                Process p = Process.Start(psi);
                p.StandardInput.Close();
                p.OutputDataReceived += delegate(object s, DataReceivedEventArgs e) { if (e.Data != null) { lock (sb) sb.AppendLine(e.Data); } };
                p.ErrorDataReceived += delegate(object s, DataReceivedEventArgs e) { if (e.Data != null) { lock (sb) sb.AppendLine(e.Data); } };
                p.BeginOutputReadLine();
                p.BeginErrorReadLine();
                if (!p.WaitForExit(timeoutMs))
                {
                    try { p.Kill(); } catch (Exception) { }
                }
                p.WaitForExit();
            }
            catch (Exception ex)
            {
                lock (sb) sb.AppendLine("adb error: " + ex.Message);
            }
            lock (sb) return sb.ToString().Trim();
        }

        void RefreshDevices(bool manual)
        {
            if (adb == null) return;
            string outText = RunAdb("devices", 8000);
            List<string> list = new List<string>();
            foreach (string raw in outText.Split('\n'))
            {
                string line = raw.Trim();
                if (line.Length == 0) continue;
                if (line.StartsWith("List of devices")) continue;
                if (line.StartsWith("*")) continue;
                string[] parts = line.Split(new char[] { ' ', '\t' }, StringSplitOptions.RemoveEmptyEntries);
                if (parts.Length < 2) continue;
                if (parts[1] != "device") continue;
                list.Add(parts[0]);
            }
            string keep = cmbDevices.SelectedItem as string;
            if (list.Count == 0)
            {
                if (cmbDevices.Items.Count > 0 || manual)
                {
                    cmbDevices.Items.Clear();
                    serial = "";
                    SetStatus("No tablet found. Connect the USB cable and turn on USB debugging.");
                }
                return;
            }
            bool same = (list.Count == cmbDevices.Items.Count);
            if (same)
            {
                for (int i = 0; i < list.Count; i++) if (list[i] != (string)cmbDevices.Items[i]) same = false;
            }
            if (!same)
            {
                cmbDevices.Items.Clear();
                foreach (string s in list) cmbDevices.Items.Add(s);
                int pick = 0;
                if (keep != null && list.Contains(keep)) pick = list.IndexOf(keep);
                else
                {
                    for (int i = 0; i < list.Count; i++)
                    {
                        if (!list[i].StartsWith("emulator-") && !list[i].StartsWith("127.0.0.1")) { pick = i; break; }
                    }
                }
                cmbDevices.SelectedIndex = pick;
            }
            if (serial.Length == 0 && cmbDevices.SelectedItem != null) serial = (string)cmbDevices.SelectedItem;
            if (serial.Length == 0) return;
            SetStatus("Tablet: " + serial + ". Ready.");

            // If the helper is already on the tablet (for example from an older run), show ON.
            string pids = RunAdb("-s " + serial + " shell pidof tm", 5000);
            int pid;
            if (!on && !starting && !stopping && int.TryParse(pids.Trim(), out pid))
            {
                tmPid = pid;
                SetOn("The helper is already running on the tablet. Tap OFF to stop it.");
            }
        }

        void OnDeviceChanged(object sender, EventArgs e)
        {
            if (!on && !starting && !stopping && cmbDevices.SelectedItem != null)
            {
                serial = (string)cmbDevices.SelectedItem;
            }
        }

        void OnToggle()
        {
            if (starting || stopping) return;
            if (on) StopHelper();
            else StartHelper();
        }

        void StartHelper()
        {
            if (adb == null) { SetStatus("adb.exe not found."); return; }
            if (serial.Length == 0 || cmbDevices.SelectedItem == null) { SetStatus("No tablet found."); return; }
            serial = (string)cmbDevices.SelectedItem;
            tmPid = 0;
            starting = true;
            PaintButton();
            SetStatus("Copying the helper to the tablet...");
            string dev = serial;
            int gap = (int)numGap.Value;
            int taps = (int)numTaps.Value;
            Thread t = new Thread(delegate()
            {
                try
                {
                    if (tmPath == null || !File.Exists(tmPath)) { FailStart("Helper file is missing."); return; }
                    string push = RunAdb("-s " + dev + " push \"" + tmPath + "\" " + REMOTE, 20000);
                    LogAdb(push);
                    string chmod = RunAdb("-s " + dev + " shell chmod 755 " + REMOTE, 8000);
                    if (chmod.Length > 0) LogAdb(chmod);

                    // Stop an old copy first.
                    string pids = RunAdb("-s " + dev + " shell pidof tm", 5000);
                    foreach (string s in pids.Split(new char[] { ' ', '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
                    {
                        int oldPid;
                        if (int.TryParse(s, out oldPid)) RunAdb("-s " + dev + " shell kill -TERM " + oldPid, 5000);
                    }
                    if (pids.Trim().Length > 0) Thread.Sleep(1500);

                    if (closing) { FailStart("Closed."); return; }

                    ProcessStartInfo psi = new ProcessStartInfo(adb, "-s " + dev + " shell " + REMOTE + " " + RUN_SECONDS + " " + gap + " " + taps);
                    psi.UseShellExecute = false;
                    psi.CreateNoWindow = true;
                    psi.RedirectStandardOutput = true;
                    psi.RedirectStandardError = true;
                    Process p = new Process();
                    p.StartInfo = psi;
                    p.OutputDataReceived += OnHelperLine;
                    p.ErrorDataReceived += OnHelperLine;
                    PostStatus("Starting. Lift your fingers from the tablet screen...");
                    tmProc = p;
                    p.Start();
                    p.BeginOutputReadLine();
                    p.BeginErrorReadLine();

                    // Find the helper process id on the tablet.
                    for (int i = 0; i < 24; i++)
                    {
                        Thread.Sleep(250);
                        if (p.HasExited) break;
                        string pidOut = RunAdb("-s " + dev + " shell pidof tm", 5000);
                        int id;
                        if (int.TryParse(pidOut.Trim(), out id)) { tmPid = id; break; }
                    }
                }
                catch (Exception ex)
                {
                    FailStart("Start failed: " + ex.Message);
                }
            });
            t.IsBackground = true;
            t.Start();
        }

        void OnHelperLine(object sender, DataReceivedEventArgs e)
        {
            if (e.Data == null) return;
            string line = e.Data.Trim();
            if (line.Length == 0) return;
            Log("tm: " + line);
            if (line.StartsWith("ON for"))
            {
                if (!closing) SetOn("ON. Short taps are multiplied. Tap OFF to stop or change Taps.");
            }
            else if (line.StartsWith("OFF"))
            {
                if (!starting && !closing) SetOff("OFF. The helper stopped.");
            }
            else if (starting && (line.StartsWith("uhid") || line.StartsWith("No touchscreen") || line.StartsWith("Bad screen") || line.StartsWith("grab")))
            {
                FailStart(line);
            }
        }

        void PostStatus(string text)
        {
            if (IsDisposed) return;
            BeginInvoke(new Action(delegate { SetStatus(text); }));
        }

        void FailStart(string why)
        {
            if (closing) return;
            try
            {
                BeginInvoke(new Action(delegate
                {
                    starting = false;
                    on = false;
                    KillLocalProc();
                    PaintButton();
                    SetStatus("Could not start: " + why);
                    Log("Start failed: " + why);
                }));
            }
            catch (Exception) { }
        }

        void SetOn(string text)
        {
            if (IsDisposed) return;
            if (InvokeRequired)
            {
                try { BeginInvoke(new Action(delegate { SetOn(text); })); } catch (Exception) { }
                return;
            }
            starting = false;
            stopping = false;
            on = true;
            PaintButton();
            SetStatus(text);
        }

        void SetOff(string text)
        {
            if (IsDisposed) return;
            if (InvokeRequired)
            {
                try { BeginInvoke(new Action(delegate { SetOff(text); })); } catch (Exception) { }
                return;
            }
            starting = false;
            stopping = false;
            on = false;
            tmPid = 0;
            PaintButton();
            SetStatus(text);
        }

        void StopHelper()
        {
            stopping = true;
            PaintButton();
            SetStatus("Stopping...");
            string dev = serial;
            Thread t = new Thread(delegate()
            {
                try
                {
                    string pids = RunAdb("-s " + dev + " shell pidof tm", 5000);
                    foreach (string s in pids.Split(new char[] { ' ', '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
                    {
                        int id;
                        if (int.TryParse(s, out id)) RunAdb("-s " + dev + " shell kill -TERM " + id, 5000);
                    }
                    if (tmPid != 0) RunAdb("-s " + dev + " shell kill -TERM " + tmPid, 5000);
                    if (tmProc != null && !tmProc.HasExited) tmProc.WaitForExit(4000);
                }
                catch (Exception) { }
                KillLocalProc();
                if (!closing) SetOff("OFF. Extra taps stopped.");
            });
            t.IsBackground = true;
            t.Start();
        }

        void StopBlocking()
        {
            if (adb != null && serial.Length > 0)
            {
                try
                {
                    string pids = RunAdb("-s " + serial + " shell pidof tm", 4000);
                    foreach (string s in pids.Split(new char[] { ' ', '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
                    {
                        int id;
                        if (int.TryParse(s, out id)) RunAdb("-s " + serial + " shell kill -TERM " + id, 4000);
                    }
                    if (tmPid != 0) RunAdb("-s " + serial + " shell kill -TERM " + tmPid, 4000);
                }
                catch (Exception) { }
            }
            KillLocalProc();
        }

        void KillLocalProc()
        {
            try
            {
                if (tmProc != null && !tmProc.HasExited) tmProc.Kill();
            }
            catch (Exception) { }
            tmProc = null;
        }

        void OnClosing(object sender, FormClosingEventArgs e)
        {
            if (on || starting || stopping)
            {
                closing = true;
                timer.Stop();
                StopBlocking();
            }
        }

        void PaintButton()
        {
            if (starting || stopping)
            {
                btnToggle.Text = "...";
                btnToggle.BackColor = Color.FromArgb(154, 123, 31);
            }
            else if (on)
            {
                btnToggle.Text = "ON";
                btnToggle.BackColor = Color.FromArgb(46, 158, 79);
            }
            else
            {
                btnToggle.Text = "OFF";
                btnToggle.BackColor = Color.FromArgb(85, 85, 94);
            }
            cmbDevices.Enabled = !(on || starting || stopping);
            btnRefresh.Enabled = cmbDevices.Enabled;
            numGap.Enabled = !(on || starting || stopping);
            numTaps.Enabled = !(on || starting || stopping);
        }

        void SetStatus(string text)
        {
            lblStatus.Text = text;
        }

        void LogAdb(string text)
        {
            foreach (string l in text.Split('\n'))
            {
                string s = l.Trim();
                if (s.Length > 0) Log("adb: " + s);
            }
        }

        void Log(string line)
        {
            if (IsDisposed) return;
            if (InvokeRequired)
            {
                try { BeginInvoke(new Action(delegate { Log(line); })); } catch (Exception) { }
                return;
            }
            string stamp = DateTime.Now.ToString("HH:mm:ss");
            txtLog.AppendText(stamp + "  " + line + "\r\n");
        }
    }
}
