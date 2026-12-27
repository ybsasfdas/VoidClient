//! Non-admin Windows process smoothness boost for VoidClient.
//!
//! - Sets Minecraft JVM process priority (Normal / Above Normal / High).
//! - Opts the process out of Windows EcoQoS (Efficiency Mode) and timer coalescing.
//! - Optionally avoids CPU Core 0 interrupts on 8+ logical-thread CPUs.
//! - Holds a 1 ms multimedia timer period while the game is running.
//! - Trims the idle launcher working set when hiding behind Minecraft.

use oneclient_common::VoidWinPriority;

#[cfg(windows)]
mod imp {
    use std::ffi::c_void;

    use oneclient_common::VoidWinPriority;

    const PROCESS_SET_INFORMATION: u32 = 0x0200;
    const PROCESS_QUERY_LIMITED_INFORMATION: u32 = 0x1000;
    const NORMAL_PRIORITY_CLASS: u32 = 0x0000_0020;
    const ABOVE_NORMAL_PRIORITY_CLASS: u32 = 0x0000_8000;
    const HIGH_PRIORITY_CLASS: u32 = 0x0000_0080;
    const PROCESS_POWER_THROTTLING_INFO_CLASS: u32 = 4;
    const PROCESS_POWER_THROTTLING_CURRENT_VERSION: u32 = 1;
    const PROCESS_POWER_THROTTLING_EXECUTION_SPEED: u32 = 0x1;
    const PROCESS_POWER_THROTTLING_IGNORE_TIMER_RESOLUTION: u32 = 0x4;
    const TIMERR_NOERROR: u32 = 0;

    #[repr(C)]
    struct ProcessPowerThrottlingState {
        version: u32,
        control_mask: u32,
        state_mask: u32,
    }

    #[link(name = "kernel32")]
    unsafe extern "system" {
        fn OpenProcess(desired_access: u32, inherit_handle: i32, process_id: u32) -> *mut c_void;
        fn GetCurrentProcess() -> *mut c_void;
        fn SetPriorityClass(process: *mut c_void, priority_class: u32) -> i32;
        fn SetProcessInformation(
            process: *mut c_void,
            process_information_class: u32,
            process_information: *const c_void,
            process_information_size: u32,
        ) -> i32;
        fn GetProcessAffinityMask(
            process: *mut c_void,
            process_affinity_mask: *mut usize,
            system_affinity_mask: *mut usize,
        ) -> i32;
        fn SetProcessAffinityMask(process: *mut c_void, process_affinity_mask: usize) -> i32;
        fn SetProcessWorkingSetSize(
            process: *mut c_void,
            min_working_set_size: usize,
            max_working_set_size: usize,
        ) -> i32;
        fn CloseHandle(object: *mut c_void) -> i32;
    }

    #[link(name = "winmm")]
    unsafe extern "system" {
        fn timeBeginPeriod(period: u32) -> u32;
        fn timeEndPeriod(period: u32) -> u32;
    }

    pub fn boost_game_process(pid: u32, priority: VoidWinPriority, avoid_core0: bool) {
        let prio_class = match priority {
            VoidWinPriority::Normal => NORMAL_PRIORITY_CLASS,
            VoidWinPriority::AboveNormal => ABOVE_NORMAL_PRIORITY_CLASS,
            VoidWinPriority::High => HIGH_PRIORITY_CLASS,
        };

        unsafe {
            let handle = OpenProcess(
                PROCESS_SET_INFORMATION | PROCESS_QUERY_LIMITED_INFORMATION,
                0,
                pid,
            );
            if handle.is_null() {
                tracing::debug!(pid, "could not open game process for priority boost");
                return;
            }

            if SetPriorityClass(handle, prio_class) != 0 {
                tracing::info!(pid, ?priority, "set game process priority");
            }

            // Disable EcoQoS and Windows 11 timer resolution throttling (fallback to EcoQoS-only on Win10)
            let full = ProcessPowerThrottlingState {
                version: PROCESS_POWER_THROTTLING_CURRENT_VERSION,
                control_mask: PROCESS_POWER_THROTTLING_EXECUTION_SPEED
                    | PROCESS_POWER_THROTTLING_IGNORE_TIMER_RESOLUTION,
                state_mask: 0,
            };
            let size = std::mem::size_of::<ProcessPowerThrottlingState>() as u32;
            let ok = SetProcessInformation(
                handle,
                PROCESS_POWER_THROTTLING_INFO_CLASS,
                (&raw const full).cast::<c_void>(),
                size,
            );
            if ok == 0 {
                let win10 = ProcessPowerThrottlingState {
                    version: PROCESS_POWER_THROTTLING_CURRENT_VERSION,
                    control_mask: PROCESS_POWER_THROTTLING_EXECUTION_SPEED,
                    state_mask: 0,
                };
                let _ = SetProcessInformation(
                    handle,
                    PROCESS_POWER_THROTTLING_INFO_CLASS,
                    (&raw const win10).cast::<c_void>(),
                    size,
                );
            }

            if avoid_core0 {
                let mut proc_mask: usize = 0;
                let mut sys_mask: usize = 0;
                if GetProcessAffinityMask(handle, &raw mut proc_mask, &raw mut sys_mask) != 0
                    && proc_mask.count_ones() >= 8
                {
                    let trimmed = proc_mask & !0b11usize;
                    if trimmed != 0 && SetProcessAffinityMask(handle, trimmed) != 0 {
                        tracing::info!(pid, mask = format_args!("{trimmed:#x}"), "moved game threads off Core 0");
                    }
                }
            }

            let _ = CloseHandle(handle);
        }
    }

    pub fn trim_launcher_working_set() {
        unsafe {
            let _ = SetProcessWorkingSetSize(GetCurrentProcess(), usize::MAX, usize::MAX);
        }
    }

    pub struct TimerResolutionGuard {
        active: bool,
    }

    impl TimerResolutionGuard {
        pub fn acquire() -> Self {
            let active = unsafe { timeBeginPeriod(1) == TIMERR_NOERROR };
            if active {
                tracing::debug!("acquired 1 ms Windows timer resolution for smooth frame pacing");
            }
            Self { active }
        }
    }

    impl Drop for TimerResolutionGuard {
        fn drop(&mut self) {
            if self.active {
                unsafe {
                    let _ = timeEndPeriod(1);
                }
                tracing::debug!("released 1 ms Windows timer resolution");
            }
        }
    }
}

#[cfg(not(windows))]
mod imp {
    use oneclient_common::VoidWinPriority;

    pub fn boost_game_process(_pid: u32, _priority: VoidWinPriority, _avoid_core0: bool) {}
    pub fn trim_launcher_working_set() {}

    pub struct TimerResolutionGuard;

    impl TimerResolutionGuard {
        pub fn acquire() -> Self {
            Self
        }
    }
}

pub use imp::{TimerResolutionGuard, boost_game_process, trim_launcher_working_set};
